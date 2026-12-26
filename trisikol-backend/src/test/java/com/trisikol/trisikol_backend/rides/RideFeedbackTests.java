package com.trisikol.trisikol_backend.rides;

import com.trisikol.test.TestApi;
import com.trisikol.trisikol_backend.auth.*;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:feedback-tests;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "trisikol.dispatch.require-location=false"})
@Import(TripWorkflowTests.RoutingStub.class)
class RideFeedbackTests {
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    @Autowired RideRepository rides;
    @Autowired RideFeedbackRepository feedback;
    @Autowired TransactionTemplate transactions;
    static int next = 8600;
    TestApi.Session session(Account.Role role) throws Exception {
        return TestApi.create(accounts, port, role, String.format("0917%07d", next++));
    }
    long ride(TestApi.Session passenger, TestApi.Session driver, String status) throws Exception {
        var quote = passenger.api().request("POST", "/passenger/quotes", TestApi.quoteInput(1), 201);
        // Isolated fixture: no cloud records, cash ledger, queue or driver actions modified.
        return transactions.execute(tx -> {
            var ride = new Ride(); ride.quoteId = quote.get("quoteId").asText();
            ride.passengerId = passenger.account().getId(); ride.driverId = driver.account().getId();
            ride.status = status; ride.createdAt = Instant.now(); ride.updatedAt = Instant.now();
            if (status.equals("COMPLETED")) ride.completedAt = Instant.now();
            return rides.saveAndFlush(ride).id;
        });
    }
    @Test void ownerCanRateOnceAndRepeatSameRequestSafely() throws Exception {
        var passenger = session(Account.Role.PASSENGER); var driver = session(Account.Role.DRIVER);
        var stranger = session(Account.Role.PASSENGER);
        long id = ride(passenger, driver, "COMPLETED"); String path = "/passenger/rides/" + id + "/rating";
        assertEquals(id, passenger.api().get("/passenger/ratings/pending").get(0).get("rideId").asLong());
        assertEquals(0, stranger.api().get("/passenger/ratings/pending").size());
        stranger.api().request("POST", path, Map.of("stars", 5, "skipped", false), 404);
        driver.api().request("POST", path, Map.of("stars", 5, "skipped", false), 403);
        assertEquals(403, passenger.api().send("POST", path, "{\"stars\":5,\"skipped\":false}", false).statusCode());
        passenger.api().request("POST", path, Map.of("stars", 5, "skipped", false), 200);
        passenger.api().request("POST", path, Map.of("stars", 5, "skipped", false), 200);
        passenger.api().request("POST", path, Map.of("stars", 1, "skipped", false), 409);
        assertEquals(5, feedback.findById(id).orElseThrow().stars);
        assertEquals(0, passenger.api().get("/passenger/ratings/pending").size());
    }
    @Test void skipPersistsAndInvalidOrUncompletedRatingsAreRejected() throws Exception {
        var passenger = session(Account.Role.PASSENGER); var driver = session(Account.Role.DRIVER);
        long active = ride(passenger, driver, "IN_PROGRESS");
        passenger.api().request("POST", "/passenger/rides/" + active + "/rating", Map.of("stars", 5, "skipped", false), 409);
        long id = ride(passenger, driver, "COMPLETED"); String path = "/passenger/rides/" + id + "/rating";
        for (int stars : new int[] {0, 6}) passenger.api().request("POST", path, Map.of("stars", stars, "skipped", false), 400);
        passenger.api().request("POST", path, Map.of("stars", 2.5, "skipped", false), 400);
        passenger.api().request("POST", path, Map.of("stars", 5, "skipped", true), 400);
        passenger.api().request("POST", path, Map.of("skipped", false), 400);
        passenger.api().request("POST", path, Map.of("skipped", true), 200);
        passenger.api().request("POST", path, Map.of("skipped", true), 200);
        assertTrue(feedback.findById(id).orElseThrow().skipped);
        assertNull(feedback.findById(id).orElseThrow().stars);
        assertEquals(0, passenger.api().get("/passenger/ratings/pending").size());
    }
}
