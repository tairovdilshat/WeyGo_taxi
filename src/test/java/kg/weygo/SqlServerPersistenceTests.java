package kg.weygo;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.UUID;
import kg.weygo.entity.DriverProfile;
import kg.weygo.entity.Role;
import kg.weygo.entity.User;
import kg.weygo.repository.DriverProfileRepository;
import kg.weygo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "tomtom.routing.key=")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "WEYGO_SQL_TEST", matches = "true")
class SqlServerPersistenceTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired DriverProfileRepository profiles;
    @Autowired PasswordEncoder encoder;
    @Autowired EntityManager entityManager;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    @Transactional
    void roundTripBookingInSqlServer() throws Exception {
        assertThat(jdbc.queryForObject("SELECT DB_NAME()",String.class)).isEqualToIgnoringCase("weygo_db");
        var admin = user("test-admin").roles("ADMIN");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/admin/settings")
                .with(admin).with(csrf()).contentType("application/json").content("""
                        {"manual":true,"trafficLevel":6,"timeFactor":1.58,"priceMultiplier":1.25}
                        """)).andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();
        var saved = entityManager.find(kg.weygo.entity.PricingSettings.class, 1);
        assertThat(saved.getTimeFactor()).isEqualByComparingTo("1.58");
        assertThat(saved.getPriceMultiplier()).isEqualByComparingTo("1.25");
        assertThat(saved.getTrafficLevel()).isEqualTo(6);
        assertThat(saved.isManual()).isTrue();
        String login = "t-" + UUID.randomUUID().toString().substring(0,12);
        var owner = users.saveAndFlush(new User("Тест",login,"test-only",Role.CLIENT));
        var session = new org.springframework.mock.web.MockHttpSession();
        var body = mapper.createObjectNode();
        body.putObject("from").put("lat",42.87).put("lon",74.57);
        body.putObject("to").put("lat",42.88).put("lon",74.59);
        var estimate = mvc.perform(post("/api/routes/estimate").session(session).with(user(login).roles("CLIENT"))
                .with(csrf()).contentType("application/json").content(body.toString())).andExpect(status().isOk());
        var quote = mapper.readTree(estimate.andReturn().getResponse().getContentAsByteArray());
        assertThat(quote.path("source").asText()).isEqualTo("DEMO");
        assertThat(quote.path("timeFactor").asDouble()).isEqualTo(1.58);
        body.put("quoteId",quote.path("quoteId").asText()).put("tariff","ECONOMY")
                .put("priceSom",quote.path("priceSom").asLong())
                .put("distanceMeters",quote.at("/route/distanceMeters").asInt())
                .put("durationSeconds",quote.at("/route/travelTimeInSeconds").asInt())
                .put("pickupAddress","Чүй, 10").put("destinationAddress","Ош базары, 259/2");
        var response = mvc.perform(post("/api/client/rides").session(session).with(user(login).roles("CLIENT"))
                .with(csrf()).contentType("application/json").content(body.toString())).andExpect(status().isOk());
        long id = mapper.readTree(response.andReturn().getResponse().getContentAsByteArray()).path("id").asLong();
        entityManager.clear();
        var ride = entityManager.find(kg.weygo.entity.RideRequest.class,id);
        assertThat(ride.getPassenger().getId()).isEqualTo(owner.getId());
        assertThat(ride.getPickupAddress()).isEqualTo("Чүй, 10");
        assertThat(ride.getDestinationAddress()).isEqualTo("Ош базары, 259/2");
        assertThat(ride.getPickupLat()).isEqualTo(42.87);
        assertThat(ride.getDestinationLon()).isEqualTo(74.59);
        assertThat(ride.getPriceSom()).isEqualTo(body.path("priceSom").asLong());
        assertThat(ride.getDurationSeconds()).isEqualTo(body.path("durationSeconds").asInt());
        assertThat(ride.getDistanceMeters()).isEqualTo(body.path("distanceMeters").asInt());
        assertThat(ride.getTariff()).isEqualTo("ECONOMY");
        assertThat(ride.getStatus().name()).isEqualTo("WAITING");
        String driverLogin = "d" + login;
        var driver = users.saveAndFlush(new User("Driver", driverLogin, "test-only", Role.DRIVER));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/driver/availability")
                .with(user(driverLogin).roles("DRIVER")).with(csrf()).contentType("application/json")
                .content("{\"available\":true}")).andExpect(status().isOk());
        for (String view : new String[]{"ACTIVE","RECENT","DRIVERS","FREE","CLIENTS"}) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/admin/overview")
                    .with(admin).param("view",view)).andExpect(status().isOk());
        }
        for (String step : new String[]{"accept","arrive","start","complete"}) {
            mvc.perform(post("/api/driver/rides/" + id + "/" + step)
                    .with(user(driverLogin).roles("DRIVER")).with(csrf())).andExpect(status().isOk());
            entityManager.flush();
            entityManager.clear();
            ride = entityManager.find(kg.weygo.entity.RideRequest.class,id);
            assertThat(ride.getDriver().getId()).isEqualTo(driver.getId());
            assertThat(ride.getStatus().name()).isEqualTo(switch(step) {
                case "accept","arrive" -> "ASSIGNED";
                case "start" -> "IN_PROGRESS";
                default -> "COMPLETED";
            });
        }
    }

    @Test
    @Transactional // Roll back the two test accounts and profile, even if an assertion fails.
    void readsStoredAdminAndRoundTripsDriverAndClient() {
        assertThat(jdbc.queryForObject("SELECT DB_NAME()", String.class)).isEqualToIgnoringCase("weygo_db");
        assertThat(users.findByLogin("admin").orElseThrow().getRole()).isEqualTo(Role.ADMIN);

        String id = UUID.randomUUID().toString().substring(0, 12);
        String hash = encoder.encode(UUID.randomUUID().toString());
        User client = users.save(new User("Тест Өмүр", "c-" + id, hash, Role.CLIENT));
        User driver = users.save(new User("Тест Үмүт", "d-" + id, hash, Role.DRIVER));
        DriverProfile profile = new DriverProfile();
        profile.setUser(driver);
        profile.setPassportNumber("TEST");
        profile.setIssuedBy("Тест");
        profile.setIssuedOn(LocalDate.of(2024, 1, 1));
        profile.setDriverPhoto("driver.png");
        profile.setDocumentPhoto("document.png");
        profile.setCarPhoto("car.png");
        profile.setBrand("Test");
        profile.setModel("Model");
        profile.setColor("Чёрный");
        profile.setPlate("TEST");
        profiles.saveAndFlush(profile);
        entityManager.clear();

        var savedClient = users.findById(client.getId()).orElseThrow();
        assertThat(savedClient.getRole()).isEqualTo(Role.CLIENT);
        assertThat(savedClient.getFullName()).isEqualTo("Тест Өмүр");
        var savedProfile = profiles.findById(profile.getId()).orElseThrow();
        assertThat(savedProfile.getUser().getId()).isEqualTo(driver.getId());
        assertThat(savedProfile.getUser().getRole()).isEqualTo(Role.DRIVER);
        assertThat(savedProfile.getUser().getFullName()).isEqualTo("Тест Үмүт");
        assertThat(savedProfile.getDocumentPhoto()).isEqualTo("document.png");
        assertThat(savedProfile.getColor()).isEqualTo("Чёрный");
    }
}
