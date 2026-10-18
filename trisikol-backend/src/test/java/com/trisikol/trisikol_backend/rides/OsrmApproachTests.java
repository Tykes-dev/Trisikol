package com.trisikol.trisikol_backend.rides;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class OsrmApproachTests {
    @Test void zeroRoadDistanceIsFreeForAnApproachButNotAValidPassengerTrip() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/route/v1/driving/", exchange -> {
            byte[] body = "{\"code\":\"Ok\",\"routes\":[{\"distance\":0,\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[120.6,15],[120.6,15]]}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length); exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        try {
            var routing = new OsrmRouting("http://127.0.0.1:" + server.getAddress().getPort());
            var from = new RoadRouting.Point(15, 120.6); var to = new RoadRouting.Point(15.00001, 120.6);
            assertEquals(0, routing.approach(from, to).distanceKm().signum());
            assertThrows(ResponseStatusException.class, () -> routing.route(from, to));
        } finally { server.stop(0); }
    }
}
