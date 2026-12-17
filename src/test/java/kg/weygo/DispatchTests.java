package kg.weygo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kg.weygo.entity.*;
import kg.weygo.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:dispatch;MODE=MSSQLServer",
        "spring.datasource.username=sa","spring.datasource.password=", "weygo.tomtom.key=",
        "weygo.admin-password=test-only", "carto.api.key=test-basemap-key", "tomtom.routing.key=",
        "tomtom.traffic.key=test-public-traffic"})
@AutoConfigureMockMvc
@Transactional
class DispatchTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired RideRequestRepository rides;
    @Autowired PricingSettingsRepository settings;

    static final String ADMIN = "/api/admin/settings", ROUTE = "/api/routes/estimate";
    static final String DEMO = """
            {"manual":true,"trafficLevel":10,"priceMultiplier":1.5}
            """;
    static final String TRIP = """
            {"from":{"lat":42.87,"lon":74.56},"to":{"lat":42.89,"lon":74.60}}
            """;

    @Test
    void profileHistoryAndPrivateRideChannel() throws Exception {
        var customer=users.save(new User("Guest","guest","hash",Role.CLIENT));
        var driver=users.save(new User("Driver","taxi","hash",Role.DRIVER));
        var c=user("guest").roles("CLIENT");
        var d=user("taxi").roles("DRIVER");
        var json=MediaType.APPLICATION_JSON;
        mvc.perform(put("/api/client/account").with(c).with(csrf()).contentType(json).content("""
                {"name":"Alice","payment":"CARD","home":{"label":"Centre","lat":42.8,"lon":74.6}}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.home.label").value("Centre"));
        mvc.perform(get("/api/client/account").with(c)).andExpect(jsonPath("$.payment").value("CARD"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(get("/api/client/account").with(d)).andExpect(status().isForbidden());
        var r=new RideRequest();
        r.setDriver(driver);
        r.setPassenger(customer);
        r.setStatus(RideRequest.Status.ASSIGNED);
        r.setPickupAddress("Centre"); r.setDestinationAddress("Park");
        r.setPickupLat(42.8); r.setPickupLon(74.6); r.setDestinationLat(42.9); r.setDestinationLon(74.7);
        r.setDurationSeconds(300); r.setDistanceMeters(2000); r.setPriceSom(150L); r.setTariff("ECONOMY");
        rides.saveAndFlush(r);
        var client="/api/client/trips/"+r.getId();
        var taxi="/api/driver/trips/"+r.getId();
        mvc.perform(get(client).with(user("other").roles("CLIENT"))).andExpect(status().isNotFound());
        mvc.perform(post(client+"/messages").with(c).with(csrf()).contentType(json).content("""
                {"body":"  hello "}
                """)).andExpect(jsonPath("$.sender").value("CLIENT"));
        mvc.perform(put(taxi).with(d).with(csrf()).contentType(json).content("""
                {"point":{"lat":42.88,"lon":74.65},"ageMillis":100}
                """)).andExpect(jsonPath("$.messages[0].body").value("hello"));
        mvc.perform(get(client).with(c)).andExpect(jsonPath("$.point.lat").value(42.88));
        mvc.perform(put(taxi).with(d).with(csrf()).contentType(json).content("""
                {"point":{"lat":42.88,"lon":74.65},"ageMillis":16000}
                """)).andExpect(jsonPath("$.point").isEmpty());
        r.setStatus(RideRequest.Status.COMPLETED);
        rides.saveAndFlush(r);
        mvc.perform(get(client).with(c)).andExpect(status().isNotFound());
        mvc.perform(get("/api/client/history").with(c)).andExpect(jsonPath("$.items[0].price").value(150));
    }

    private JsonNode estimate() throws Exception {
        var result = mvc.perform(post(ROUTE).with(user("a").roles("CLIENT")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(TRIP)).andExpect(status().isOk());
        return mapper.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    @Test
    void noPageSendsMapKeysToTheBrowser() throws Exception {
        for (Role role : Role.values()) {
            String login = "carto-" + role.name();
            users.save(new User("Test", login, "hash", role));
            String path = switch (role) {
                case CLIENT -> "/client/home";
                case DRIVER -> "/driver/home";
                case ADMIN -> "/admin/dashboard";
            };
            String html = mvc.perform(get(path).with(user(login).roles(role.name())))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(html).doesNotContain("test-basemap-key", "data-carto-key");
            assertThat(html).doesNotContain("test-public-traffic", "data-traffic-key");
        }
    }

    @Test
    void onlyOwnerCanBookTheQuotedPriceAndRetry() throws Exception {
        var client = users.saveAndFlush(new User("А", "alice", "hash", Role.CLIENT));
        users.saveAndFlush(new User("Б", "bob", "hash", Role.CLIENT));
        var session = new org.springframework.mock.web.MockHttpSession();
        String path = "/api/client/rides";
        var estimate = mvc.perform(post(ROUTE).session(session).with(user("alice").roles("CLIENT")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(TRIP)).andExpect(status().isOk());
        var quote = mapper.readTree(estimate.andReturn().getResponse().getContentAsByteArray());
        var order = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(TRIP);
        order.put("quoteId", quote.path("quoteId").asText()).put("tariff","COMFORT")
                .put("distanceMeters",quote.at("/route/distanceMeters").asInt())
                .put("durationSeconds",quote.at("/route/travelTimeInSeconds").asInt())
                .put("pickupAddress","Чүй, 12").put("destinationAddress","Бөкөнбаев, 25")
                .put("priceSom",quote.at("/fares/COMFORT").asLong());
        for (String role : new String[]{"DRIVER","ADMIN"}) {
            mvc.perform(post(path).session(session).with(user("alice").roles(role)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(order.toString())).andExpect(status().isForbidden());
        }
        mvc.perform(post(path).session(session).with(user("alice").roles("CLIENT"))
                .contentType(MediaType.APPLICATION_JSON).content(order.toString())).andExpect(status().isForbidden());
        mvc.perform(post(path).session(session).with(user("bob").roles("CLIENT")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(order.toString())).andExpect(status().isConflict());
        for (String field : new String[]{"priceSom","durationSeconds","distanceMeters"}) {
            mvc.perform(post(path).session(session).with(user("alice").roles("CLIENT")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(order.deepCopy().put(field,1).toString()))
                    .andExpect(status().isConflict());
        }
        assertThat(rides.count()).isZero();
        for (int i = 0; i < 2; i++) {
            mvc.perform(post(path).session(session).with(user("alice").roles("CLIENT")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(order.toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WAITING"))
                    .andExpect(jsonPath("$.priceSom").value(order.path("priceSom").asInt()));
        }
        assertThat(rides.count()).isOne();
        var saved = rides.findAll().get(0);
        assertThat(saved.getPassenger().getId()).isEqualTo(client.getId());
        assertThat(saved.getTariff()).isEqualTo("COMFORT");
        String cancel="/api/client/rides/"+saved.getId()+"/cancel";
        mvc.perform(post(cancel).with(user("bob").roles("CLIENT")).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post(cancel).with(user("alice").roles("CLIENT")).with(csrf())).andExpect(jsonPath("$.ride.status").value("CANCELLED"));
        assertThat(saved.getDestinationAddress()).isEqualTo("Бөкөнбаев, 25");
    }

    @Test
    void faresAndValidation() throws Exception {
        var quote = estimate();
        assertThat(quote.path("tariff").asText()).isEqualTo("ECONOMY");
        assertThat(quote.path("priceSom")).isEqualTo(quote.at("/fares/ECONOMY"));
        assertThat(quote.at("/fares/COMFORT").asLong()).isGreaterThan(quote.path("priceSom").asLong());
        String business = TRIP.replace("\"from\":", "\"tariff\":\"BUSINESS\",\"from\":");
        mvc.perform(post(ROUTE).with(user("a").roles("CLIENT")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(business))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tariff").value("BUSINESS"))
                .andExpect(jsonPath("$.priceSom").value(quote.at("/fares/BUSINESS").asInt()));
        mvc.perform(post(ROUTE).with(user("a").roles("CLIENT")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(business.replace("BUSINESS","UNKNOWN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void settingsAndQuote() throws Exception {
        var first = estimate();
        assertThat(first.path("source").asText()).isEqualTo("FALLBACK");
        mvc.perform(put(ADMIN).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEMO))
                .andExpect(status().isOk()).andExpect(jsonPath("$.timeFactor").value(1.9));
        assertThat(settings.findById(1).orElseThrow().isManual()).isTrue();
        var next = estimate();
        assertThat(next.path("source").asText()).isEqualTo("DEMO");
        assertThat(next.path("surge").asDouble()).isEqualTo(1.5);
        assertThat(next.at("/route/travelTimeInSeconds").asInt()).isGreaterThan(first.at("/route/travelTimeInSeconds").asInt());
        assertThat(next.path("priceSom").asInt()).isGreaterThan(first.path("priceSom").asInt());
    }

    @Test
    void driverCountsAndExclusions() throws Exception {
        var driver = users.save(new User("Test","driver-test","hash",Role.DRIVER));
        mvc.perform(put("/api/driver/availability").with(user(driver.getLogin()).roles("DRIVER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"available\":true}")).andExpect(status().isOk());
        rides.save(new RideRequest());
        var second = rides.save(new RideRequest());
        mvc.perform(get(ADMIN).with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$.freeDrivers").value(1))
                .andExpect(jsonPath("$.activeOrders").value(2)).andExpect(jsonPath("$.surge").value(1.25));
        mvc.perform(get("/api/admin/overview?view=FREE").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows.length()").value(1));
        second.setDriver(driver);
        second.setStatus(RideRequest.Status.IN_PROGRESS);
        rides.saveAndFlush(second);
        mvc.perform(put(ADMIN).with(user("admin").roles("ADMIN")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(DEMO)).andExpect(jsonPath("$.freeDrivers").value(0)).andExpect(jsonPath("$.surge").value(3.0));
        mvc.perform(get("/api/admin/overview?view=FREE").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows.length()").value(0));
        second.setStatus(RideRequest.Status.COMPLETED);
        rides.saveAndFlush(second);
        mvc.perform(get(ADMIN).with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$.freeDrivers").value(1))
                .andExpect(jsonPath("$.activeOrders").value(1));
    }

    @Test
    void authorizationCsrfAndValidation() throws Exception {
        mvc.perform(get(ADMIN)).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN).with(user("a").roles("CLIENT"))).andExpect(status().isForbidden());
        mvc.perform(put(ADMIN).with(user("a").roles("DRIVER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEMO)).andExpect(status().isForbidden());
        mvc.perform(put(ADMIN).with(user("a").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(DEMO)).andExpect(status().isForbidden());
        mvc.perform(put(ADMIN).with(user("a").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEMO.replace("10","11"))).andExpect(status().isBadRequest());
        mvc.perform(post(ROUTE).with(user("a").roles("CLIENT")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(TRIP.replace("42.87","91"))).andExpect(status().isBadRequest());
    }
    @Test
    void realSessionCanRefreshTokenAndPost() throws Exception {
        var account = users.saveAndFlush(new User("Test","session-test","hash",Role.CLIENT));
        var session = new org.springframework.mock.web.MockHttpSession();
        var auth = user("session-test").roles("CLIENT");
        var response = mvc.perform(get("/api/session").session(session).with(auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(account.getId().intValue()))
                .andReturn().getResponse();
        String token=mapper.readTree(response.getContentAsByteArray()).get("token").asText();
        mvc.perform(post(ROUTE).session(session).with(auth).header("X-CSRF-TOKEN",token)
                .contentType("application/json").content(TRIP)).andExpect(status().isOk());
    }

    @Test
    void driverFlow() throws Exception {
        mvc.perform(put(ADMIN).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DEMO)).andExpect(status().isOk());
        var rider = users.save(new User("Passenger","rider","hash",Role.CLIENT));
        users.save(new User("One","one","hash",Role.DRIVER));
        users.save(new User("Two","two","hash",Role.DRIVER));
        var r = new RideRequest();
        r.setPassenger(rider);
        r.setPickupAddress("A"); r.setDestinationAddress("B");
        r.setPickupLat(42.87); r.setPickupLon(74.56); r.setDestinationLat(42.89); r.setDestinationLon(74.60);
        r.setPriceSom(200L); r.setDistanceMeters(4000); r.setDurationSeconds(800); r.setTariff("ECONOMY");
        String feed="/api/driver/rides", path=feed+"/"+rides.saveAndFlush(r).getId()+"/";
        var one=user("one").roles("DRIVER");
        var two=user("two").roles("DRIVER");
        mvc.perform(get(feed).with(user("rider").roles("CLIENT"))).andExpect(status().isForbidden());
        mvc.perform(post(path+"accept").with(one).with(csrf())).andExpect(status().isConflict());
        for(var d : java.util.List.of(one,two))
            mvc.perform(put("/api/driver/availability").with(d).with(csrf()).contentType("application/json")
                    .content("{\"available\":true}")).andExpect(status().isOk());
        var session=new org.springframework.mock.web.MockHttpSession();
        mvc.perform(post(path+"skip").with(one).session(session).with(csrf())).andExpect(status().isOk());
        mvc.perform(get(feed).with(one).session(session)).andExpect(jsonPath("$.offers").isEmpty());
        mvc.perform(get(feed).with(two)).andExpect(jsonPath("$.offers[0].price").value(200));
        mvc.perform(post(path+"accept").with(two).with(csrf()).contentType("application/json")
                .content("{\"lat\":42.871,\"lon\":74.562}")).andExpect(jsonPath("$.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.approachMeters").isNumber());
        mvc.perform(post(path+"accept").with(one).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(path+"start").with(one).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(path+"complete").with(two).with(csrf())).andExpect(status().isConflict());
        String tracking="/api/client/rides/"+r.getId();
        var passenger=user("rider").roles("CLIENT");
        mvc.perform(get(tracking+"/approach").with(passenger)).andExpect(jsonPath("$[0].lat").value(42.871));
        mvc.perform(post(tracking+"/rating").with(passenger).with(csrf()).contentType("application/json")
                .content("{\"stars\":5}")).andExpect(status().isConflict());
        mvc.perform(get(tracking).with(user("other").roles("CLIENT"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/client/rides/current").with(passenger)).andExpect(jsonPath("$.driver.name").value("Two"));
        mvc.perform(post(path+"start").with(two).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(path+"arrive").with(two).with(csrf())).andExpect(status().isOk());
        mvc.perform(get(tracking).with(passenger)).andExpect(jsonPath("$.ride.arrived").value(true));
        mvc.perform(post(path+"start").with(two).with(csrf())).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(get(feed).with(two)).andExpect(jsonPath("$.active.id").value(r.getId().intValue()));
        mvc.perform(post(tracking+"/cancel").with(passenger).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(path+"complete").with(two).with(csrf())).andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(get(feed).with(two)).andExpect(jsonPath("$.offers").isEmpty());
        mvc.perform(get(feed+"/account").with(two)).andExpect(jsonPath("$.shiftIncome").value(200))
                .andExpect(jsonPath("$.count").value(1)).andExpect(jsonPath("$.totalIncome").value(200));
        mvc.perform(get(feed+"/account").with(one)).andExpect(jsonPath("$.totalIncome").value(0));
        mvc.perform(get("/api/client/recent").with(passenger)).andExpect(jsonPath("$[0].label").value("B"));
        mvc.perform(post(tracking+"/rating").with(passenger).with(csrf()).contentType("application/json")
                .content("{\"stars\":6}")).andExpect(status().isBadRequest());
        mvc.perform(post(tracking+"/rating").with(passenger).with(csrf()).contentType("application/json")
                .content("{\"stars\":5}")).andExpect(jsonPath("$.ride.rating").value(5));
        var next = new RideRequest();
        next.setPassenger(rider);
        next.setPickupAddress("A"); next.setDestinationAddress("B");
        next.setPickupLat(42.87); next.setPickupLon(74.56); next.setDestinationLat(42.89); next.setDestinationLon(74.60);
        next.setPriceSom(100L); next.setDistanceMeters(1000); next.setDurationSeconds(200); next.setTariff("ECONOMY");
        String another=feed+"/"+rides.saveAndFlush(next).getId()+"/";
        mvc.perform(post(another+"accept").with(two).with(csrf())).andExpect(status().isOk());
        mvc.perform(post(another+"cancel").with(one).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(another+"cancel").with(two).with(csrf())).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(get(feed+"/account").with(two)).andExpect(jsonPath("$.totalIncome").value(200));
    }

    @Test
    void overviewIsPrivateAndShowsOnlySummaryFields() throws Exception {
        String url = "/api/admin/overview";
        var admin = user("admin").roles("ADMIN");
        for (String role : java.util.List.of("CLIENT", "DRIVER")) {
            mvc.perform(get(url).with(user("other").roles(role))).andExpect(status().isForbidden());
        }
        users.save(new User("Test client","test-client","secret",Role.CLIENT));
        users.save(new User("Test driver","test-driver","secret",Role.DRIVER));
        for (int i=0; i<9; i++) rides.save(new RideRequest());
        var finished = new RideRequest();
        finished.setStatus(RideRequest.Status.COMPLETED);
        rides.saveAndFlush(finished);
        mvc.perform(get(url).with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.settings.activeOrders").value(9))
                .andExpect(jsonPath("$.more").value(true))
                .andExpect(jsonPath("$.rows.length()").value(8));
        mvc.perform(get(url).with(admin).param("page","1")).andExpect(jsonPath("$.rows.length()").value(1));
        mvc.perform(get(url).with(admin).param("view","RECENT"))
                .andExpect(jsonPath("$.rows[0].status").value("COMPLETED"));
        for (String view : java.util.List.of("CLIENTS","DRIVERS")) {
            mvc.perform(get(url).with(admin).param("view",view)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.rows[0].name").exists())
                    .andExpect(jsonPath("$.rows[0].passwordHash").doesNotExist())
                    .andExpect(jsonPath("$.rows[0].passportNumber").doesNotExist());
        }
        mvc.perform(get(url).with(admin).param("page","-1")).andExpect(status().isBadRequest());
    }

    @Test
    void adminOverridesTimeForNewPassengerQuote() throws Exception {
        String body = """
                {"manual":true,"trafficLevel":5,"priceMultiplier":1.4,"timeFactor":1.75}
                """;
        var admin = user("admin").roles("ADMIN");
        mvc.perform(put(ADMIN).with(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("1.75","2.10"))).andExpect(status().isBadRequest());
        mvc.perform(put(ADMIN).with(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk());
        assertThat(estimate().path("timeFactor").asDouble()).isEqualTo(1.75);
        mvc.perform(get("/api/admin/overview").with(admin))
                .andExpect(jsonPath("$.lastCalculation.source").value("DEMO"))
                .andExpect(jsonPath("$.lastCalculation.surge").value(1.4))
                .andExpect(jsonPath("$.settings.trafficLevel").value(5));
    }

    @Test
    void adminSectionsAndAccess() throws Exception {
        var admin=user("desk").roles("ADMIN");
        users.saveAndFlush(new User("Admin","desk","hash",Role.ADMIN));
        for(String section:java.util.List.of("map","drivers","passengers","vehicles","orders","settings","traffic","finance","pricing","analytics")){
            mvc.perform(get("/admin/"+section).with(admin)).andExpect(status().isOk());
            mvc.perform(get("/admin/"+section).with(user("other").roles("CLIENT"))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/admin/fleet").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/events").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/config").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/overview?view=DRIVERS&term=Test").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/overview?view=RECENT&term=Test").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/reports?from=2026-01-01&to=2026-01-07").with(admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(7));
        var driver=users.saveAndFlush(new User("Driver","sample","hash",Role.DRIVER));
        mvc.perform(get("/api/admin/people/"+driver.getId()).with(admin)).andExpect(status().isOk());
        mvc.perform(post("/api/admin/people/"+driver.getId()+"/block").with(admin).with(csrf()))
            .andExpect(status().isOk());
        mvc.perform(get("/api/driver/rides").with(user("sample").roles("DRIVER"))).andExpect(status().isUnauthorized());
    }

    @Test
    void tariffAndFinance() throws Exception {
        var admin=user("desk").roles("ADMIN");
        var first=estimate().path("priceSom").asLong();
        mvc.perform(put("/api/admin/rates").with(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("""
            {"base":80,"km":14,"minute":2,"economy":1,"comfort":1.3,"business":1.7}
            """)).andExpect(status().isOk());
        assertThat(estimate().path("priceSom").asLong()).isEqualTo(first+20);
        mvc.perform(put("/api/admin/commission").with(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("""
            {"percent":10}
            """)).andExpect(status().isOk()).andExpect(jsonPath("$.commission").value(10));
        var ride=new RideRequest();
        ride.setCreatedAt(java.time.Instant.parse("2026-02-01T18:10:00Z"));
        ride.setCompletedAt(java.time.Instant.parse("2026-02-01T18:40:00Z"));
        ride.setStatus(RideRequest.Status.COMPLETED);
        ride.setPriceSom(300L);
        ride.setCommissionSom(30L);
        rides.saveAndFlush(ride);
        mvc.perform(get("/api/admin/reports?from=2026-02-02&to=2026-02-02").with(admin))
           .andExpect(status().isOk()).andExpect(jsonPath("$.days[0].revenue").value(300))
           .andExpect(jsonPath("$.days[0].fee").value(30));
    }
}
