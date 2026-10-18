package com.trisikol.trisikol_backend.rides;

import com.trisikol.test.TestApi;
import com.trisikol.trisikol_backend.auth.*;
import com.trisikol.trisikol_backend.fare.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:pickup-fee-tests;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "trisikol.dispatch.require-location=false"})
@Import(PickupFeeTests.Routes.class)
class PickupFeeTests {
    static final AtomicInteger routeCalls = new AtomicInteger();
    @TestConfiguration static class Routes {
        @Bean @Primary RoadRouting routes() { return (from, to) -> {
            routeCalls.incrementAndGet();
            if (to.lat() == 15.23) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Fixture route unavailable");
            var km = to.lat() == 15.24 ? new BigDecimal("100.000") : to.lng() == 120.549433 ? new BigDecimal("0.600") : new BigDecimal("3.501");
            return new RoadRouting.Route(km, List.of(List.of(from.lat(), from.lng()), List.of(to.lat(), to.lng())));
        }; }
    }
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    @Autowired FarePolicyRepository policies;
    @Autowired CashRepository cash;
    @Autowired QuoteRepository quotes;
    @Autowired AdminReportService reports;
    @Autowired QueueRepository queue;
    static int next = 9400;
    TestApi.Session session(Account.Role role) throws Exception { return TestApi.create(accounts, port, role, String.format("0917%07d", next++)); }
    @BeforeEach void baseline() {
        queue.deleteAll(); routeCalls.set(0);
        policies.saveAndFlush(new FarePolicy(new BigDecimal("40"), new BigDecimal("1.5"), new BigDecimal("10"), new BigDecimal("1"),
            "Explicit pickup fee test policy", "TEST").withPickupFee(BigDecimal.ONE, new BigDecimal("0.500"), new BigDecimal("0.100")));
    }
    Map<String,Object> policy(int rate) { return Map.of("baseFare", 40, "baseDistanceKm", 1.5, "extraFarePerKm", 10,
        "appServiceFeePerKm", 1, "pickupFeeRate", rate, "pickupFeeStepKm", 0.5, "pickupFreeKm", 0.1, "changeReason", "Isolated pickup fee revision"); }
    TestApi.Session driver(TestApi.Session admin) throws Exception {
        var driver = session(Account.Role.DRIVER);
        admin.api().request("PUT", "/admin/drivers/" + driver.account().getId() + "/vehicle", Map.of("enabled", true,
            "bodyNumber", "PICKUP-TEST", "plateNumber", "PICKUP-TEST", "vehicleModel", "Test tricycle", "terminalId", 1), 200);
        driver.api().request("POST", "/driver/queue/join", Map.of(), 200); return driver;
    }
    @Test void exactStarted500mBoundariesAnd100mFreeAllowance() {
        String[][] cases = {{"0", "0.00"}, {"0.100", "0.00"}, {"0.101", "1.00"}, {"0.600", "1.00"},
            {"0.601", "2.00"}, {"1.100", "2.00"}, {"1.101", "3.00"}};
        for (var test : cases) assertEquals(new BigDecimal(test[1]), PickupCharge.calculate(new BigDecimal(test[0]),
            new BigDecimal("0.1"), new BigDecimal("0.5"), BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> PickupCharge.calculate(BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE));
    }
    @Test void feeIsServerCalculatedAndNotDiscountedOrAddedToTripDistance() throws Exception {
        var p = session(Account.Role.PASSENGER); var input = new HashMap<>(TestApi.quoteInput(1));
        input.put("category", "STUDENT"); input.put("pickupFee", 0); input.put("pickupDistanceKm", 0);
        var quote = p.api().request("POST", "/passenger/quotes", input, 201);
        assertEquals(0, new BigDecimal(quote.get("distanceKm").asText()).compareTo(new BigDecimal("3.501")));
        assertEquals(0, new BigDecimal(quote.get("pickupDistanceKm").asText()).compareTo(new BigDecimal("0.600")));
        assertEquals(56, quote.get("matrixFare").asInt()); assertEquals(4, quote.get("serviceFee").asInt());
        assertEquals(1, quote.get("pickupFee").asInt()); assertEquals(61, quote.get("totalFare").asInt());
        assertEquals(2, routeCalls.get());
    }
    @Test void zeroDistanceAndDisabledPickupRateDoNotRequestAnApproachRoute() throws Exception {
        var p = session(Account.Role.PASSENGER); var admin = session(Account.Role.ADMIN);
        var input = new HashMap<>(TestApi.quoteInput(1)); input.put("pickup", Map.of("lat", 15.2155, "lng", 120.5487));
        var atTerminal = p.api().request("POST", "/passenger/quotes", input, 201);
        assertEquals(0, atTerminal.get("pickupFee").asInt()); assertEquals(1, routeCalls.get());
        admin.api().request("POST", "/admin/fare-policies", policy(0), 201); routeCalls.set(0);
        var disabled = p.api().request("POST", "/passenger/quotes", TestApi.quoteInput(1), 201);
        assertEquals(0, disabled.get("pickupFee").asInt()); assertTrue(disabled.get("pickupDistanceKm").isNull());
        assertEquals(1, routeCalls.get());
    }
    @Test void failedApproachRouteNeverFallsBackToEstimatedDistanceOrSavesQuote() throws Exception {
        var p = session(Account.Role.PASSENGER); long before = quotes.count();
        var input = new HashMap<>(TestApi.quoteInput(1)); input.put("pickup", Map.of("lat", 15.23, "lng", 120.549433));
        p.api().request("POST", "/passenger/quotes", input, 503); assertEquals(before, quotes.count());
    }
    @Test void cashLedgerReceiptReportAndOldQuoteRemainConsistentAfterPolicyChange() throws Exception {
        var admin = session(Account.Role.ADMIN); var p = session(Account.Role.PASSENGER); var d = driver(admin);
        var quote = p.api().request("POST", "/passenger/quotes", TestApi.quoteInput(1), 201);
        admin.api().request("POST", "/admin/fare-policies", policy(9), 201);
        var ride = p.api().request("POST", "/passenger/rides", Map.of("quoteId", quote.get("quoteId").asText()), 201);
        long id = ride.get("id").asLong();
        for (String action : List.of("accept", "start", "complete", "complete")) d.api().request("POST", "/driver/rides/" + id + "/" + action, Map.of(), 200);
        var entry = cash.findByRideId(id).orElseThrow();
        assertEquals(0, entry.cashCollected.compareTo(new BigDecimal("75")));
        assertEquals(0, entry.driverNet.compareTo(new BigDecimal("70")));
        assertEquals(0, entry.platformDue.compareTo(new BigDecimal("5")));
        var receipt = p.api().get("/passenger/rides/" + id + "/receipt");
        assertEquals(1, receipt.get("pickupFee").asInt()); assertEquals(4, receipt.get("appServiceFee").asInt());
        var day = LocalDate.now(AdminReportService.ZONE);
        var report = reports.get(day, day, null);
        var row = report.trips().stream().filter(r -> r.rideId().equals(id)).findFirst().orElseThrow();
        assertEquals(0, row.pickupFee().compareTo(BigDecimal.ONE));
        assertEquals(0, row.platformFeesDue().compareTo(new BigDecimal("5")));
        assertEquals(0, report.totals().cashCollected().compareTo(report.totals().driverNet().add(report.totals().platformFeesDue())));
    }
    @Test void walkInsRemainFeeFreeAndOnlyAdminsCanEditPickupPolicy() throws Exception {
        var admin = session(Account.Role.ADMIN); var p = session(Account.Role.PASSENGER); var d = driver(admin);
        p.api().request("POST", "/admin/fare-policies", policy(5), 403);
        var invalid = new HashMap<>(policy(1)); invalid.put("pickupFeeStepKm", 0);
        admin.api().request("POST", "/admin/fare-policies", invalid, 400);
        var quote = d.api().request("POST", "/driver/walk-in-quotes", TestApi.quoteInput(1), 201);
        assertEquals(0, quote.get("pickupFee").asInt()); assertEquals(0, quote.get("serviceFee").asInt());
        assertEquals(quote.get("matrixFare").asInt(), quote.get("totalFare").asInt()); assertEquals(1, routeCalls.get());
    }
    @Test void extremeEditableSettingsFailClearlyInsteadOfOverflowingSavedMoney() throws Exception {
        var admin = session(Account.Role.ADMIN); var p = session(Account.Role.PASSENGER);
        var settings = new HashMap<>(policy(10000)); settings.put("pickupFeeStepKm", 0.001); settings.put("pickupFreeKm", 0);
        admin.api().request("POST", "/admin/fare-policies", settings, 201);
        var input = new HashMap<>(TestApi.quoteInput(1)); input.put("pickup", Map.of("lat", 15.24, "lng", 120.549433));
        long before = quotes.count(); p.api().request("POST", "/passenger/quotes", input, 422); assertEquals(before, quotes.count());
    }
}
