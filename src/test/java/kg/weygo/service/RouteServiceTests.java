package kg.weygo.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static kg.weygo.service.RouteService.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class RouteServiceTests {
    private final Request request = new Request(new Point(42.87,74.57), new Point(42.88,74.59));

    @Test
    void liveTrafficAndBrokenResponses() {
        var builder = RestClient.builder().baseUrl("https://api.tomtom.com");
        var mock = MockRestServiceServer.bindTo(builder).build();
        var api = new TomTomRouting(builder.build(), "test-key");
        mock.expect(requestTo(containsString("42.87,74.57:42.88,74.59/json?traffic=true")))
                .andRespond(withSuccess("""
                    {"routes":[{"summary":{"lengthInMeters":2400,"travelTimeInSeconds":611,"trafficDelayInSeconds":122},
                    "legs":[{"points":[{"latitude":42.87,"longitude":74.57},
                    {"latitude":42.88,"longitude":74.59}]}]}]}
                    """, MediaType.APPLICATION_JSON));
        mock.expect(requestTo(containsString("traffic=true"))).andRespond(withServerError());
        mock.expect(requestTo(containsString("traffic=true"))).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        var data = api.route(request).orElseThrow();
        assertThat(data.travelTimeInSeconds()).isEqualTo(611);
        assertThat(data.trafficDelayInSeconds()).isEqualTo(122);
        assertThat(data.distanceMeters()).isEqualTo(2400);
        assertThat(data.points()).containsExactly(request.from(),request.to());
        assertThat(api.route(request)).isEmpty();
        assertThat(api.route(request)).isEmpty();
        mock.verify();
    }

    @Test
    void osrmRoadGeometryAndPricesWithoutTomTom() {
        var builder = RestClient.builder().baseUrl("https://router.project-osrm.org");
        var mock = MockRestServiceServer.bindTo(builder).build();
        var osrm = new OsrmRouting(builder.build());
        mock.expect(requestTo(containsString("/driving/74.57,42.87;74.59,42.88?overview=full&geometries=geojson")))
                .andRespond(withSuccess("""
                    {"code":"Ok","routes":[{"geometry":{"type":"LineString",
                    "coordinates":[[74.57,42.87],[74.58,42.875],[74.59,42.88]]},"distance":2400,"duration":611}]}
                    """, MediaType.APPLICATION_JSON));
        var pricing = org.mockito.Mockito.mock(PricingService.class);
        var one = java.math.BigDecimal.ONE;
        org.mockito.Mockito.when(pricing.current()).thenReturn(new PricingService.State(false, 1, one, one, 0, 0, one, one));
        org.mockito.Mockito.when(pricing.rates()).thenReturn(PricingService.Rates.defaults());
        var routes = new RouteService(pricing, new TomTomRouting(""), osrm);
        var estimate = routes.estimate(new Request(request.from(), request.to(), Tariff.COMFORT, true));
        assertThat(estimate.source()).isEqualTo("OSRM");
        assertThat(estimate.route().points()).containsExactly(request.from(), new Point(42.875,74.58), request.to());
        assertThat(estimate.route().travelTimeInSeconds()).isEqualTo(611);
        assertThat(estimate.fares()).containsEntry(Tariff.ECONOMY,114L).containsEntry(Tariff.COMFORT,148L)
                .containsEntry(Tariff.BUSINESS,194L);
        assertThat(estimate.priceSom()).isEqualTo(148);
        mock.verify();
    }

    @Test
    void savedTrafficChangesOsrmDurationAndPriceForSameRoute() {
        var pricing = org.mockito.Mockito.mock(PricingService.class);
        var one = java.math.BigDecimal.ONE;
        var osrm = org.mockito.Mockito.mock(OsrmRouting.class);
        var req = new Request(request.from(),request.to(),Tariff.ECONOMY,true);
        org.mockito.Mockito.when(osrm.route(req)).thenReturn(java.util.Optional.of(
                new Path(java.util.List.of(req.from(),req.to()),5000,600)));
        org.mockito.Mockito.when(pricing.rates()).thenReturn(PricingService.Rates.defaults());
        org.mockito.Mockito.when(pricing.current()).thenReturn(
                new PricingService.State(false,1,one,one,0,0,one,one),
                new PricingService.State(false,10,new java.math.BigDecimal("1.9"),one,0,0,one,one));
        var service=new RouteService(pricing,new TomTomRouting(""),osrm);
        var before=service.estimate(req);
        var after=service.estimate(req);
        assertThat(before.priceSom()).isEqualTo(150);
        assertThat(after.route().travelTimeInSeconds()).isEqualTo(1140);
        assertThat(after.priceSom()).isEqualTo(168);
        assertThat(after.route().points()).isEqualTo(before.route().points());
        assertThat(after.pricingRevision()).isNotEqualTo(before.pricingRevision());
    }

    @Test
    void invalidRoadGeometryIsNotShown() {
        var builder = RestClient.builder().baseUrl("https://router.project-osrm.org");
        var mock = MockRestServiceServer.bindTo(builder).build();
        mock.expect(requestTo(containsString("driving"))).andRespond(withSuccess("""
                {"code":"Ok","routes":[{"geometry":{"type":"LineString","coordinates":[[1,2],[1,91]]},
                "distance":123,"duration":100}]}
                """, MediaType.APPLICATION_JSON));
        assertThat(new OsrmRouting(builder.build()).route(request)).isEmpty();
        mock.verify();
    }

    @Test
    void demandIsBounded() {
        assertThat(PricingService.demandFactor(0,0)).isEqualByComparingTo("1");
        assertThat(PricingService.demandFactor(3,0)).isEqualByComparingTo("2.5");
        assertThat(PricingService.demandFactor(4,2)).isEqualByComparingTo("1.25");
        assertThat(PricingService.demandFactor(100,1)).isEqualByComparingTo("2.5");
    }
}
