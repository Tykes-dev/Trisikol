package com.trisikol.trisikol_backend.auth;

import com.trisikol.test.TestApi;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:account-settings-tests;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.servlet.multipart.max-file-size=512KB", "spring.servlet.multipart.max-request-size=600KB"})
class AccountSettingsTests {
    @org.springframework.test.context.DynamicPropertySource
    static void disposableMysql(org.springframework.test.context.DynamicPropertyRegistry properties) {
        com.trisikol.test.DisposableMysql.register(properties);
    }
    @Value("${local.server.port}") int port;
    @Autowired AccountService accounts;
    static int next = 9100;
    TestApi.Session session() throws Exception { return TestApi.create(accounts, port, Account.Role.PASSENGER, String.format("0917%07d", next++)); }
    byte[] png(int width) throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, 32, BufferedImage.TYPE_INT_RGB), "PNG", output); return output.toByteArray();
    }
    @Test void photosArePrivateNormalizedAndRemovable() throws Exception {
        var owner = session(); var other = session(); var anonymous = new TestApi(port);
        assertEquals(401, anonymous.avatar().statusCode());
        assertEquals(403, owner.api().avatar(png(32), false).statusCode());
        assertEquals(200, owner.api().avatar(png(32), true).statusCode());
        assertFalse(owner.api().get("/auth/me").get("avatarUpdatedAt").isNull());
        var response = owner.api().avatar(); assertEquals(200, response.statusCode());
        assertEquals("image/jpeg", response.headers().firstValue("Content-Type").orElseThrow());
        assertTrue(response.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
        var normalized = ImageIO.read(new ByteArrayInputStream(response.body()));
        assertEquals(256, normalized.getWidth()); assertEquals(256, normalized.getHeight());
        assertEquals(404, other.api().avatar().statusCode());
        owner.api().request("DELETE", "/auth/avatar", null, 200);
        assertEquals(404, owner.api().avatar().statusCode());
        assertTrue(owner.api().get("/auth/me").get("avatarUpdatedAt").isNull());
    }
    @Test void rejectsSvgFakeImagesHugeDimensionsAndOversizedUploads() throws Exception {
        var owner = session();
        assertEquals(400, owner.api().avatar("<svg onload='alert(1)'/>".getBytes(), true).statusCode());
        assertEquals(400, owner.api().avatar(png(2049), true).statusCode());
        assertEquals(413, owner.api().avatar(new byte[530000], true).statusCode());
        assertEquals(404, owner.api().avatar().statusCode());
    }
    @Test void passwordChangeRequiresCurrentPasswordAndRevokesAllSessions() throws Exception {
        var owner = session(); var second = new TestApi(port); assertEquals(204, second.login(owner.account().getMobile(), TestApi.PASSWORD));
        String changed = "New-isolated-test-password-2026!";
        var body = Map.of("currentPassword", TestApi.PASSWORD, "newPassword", changed);
        assertEquals(403, owner.api().send("POST", "/auth/password", TestApi.JSON.writeValueAsString(body), false).statusCode());
        owner.api().request("POST", "/auth/password", Map.of("currentPassword", "wrong", "newPassword", changed), 400);
        owner.api().request("POST", "/auth/password", Map.of("currentPassword", TestApi.PASSWORD, "newPassword", "short"), 400);
        owner.api().request("POST", "/auth/password", Map.of("currentPassword", TestApi.PASSWORD, "newPassword", TestApi.PASSWORD), 400);
        owner.api().request("POST", "/auth/password", body, 204);
        owner.api().request("GET", "/auth/me", null, 401);
        second.request("GET", "/auth/me", null, 401);
        assertEquals(401, owner.api().login(owner.account().getMobile(), TestApi.PASSWORD));
        assertEquals(204, owner.api().login(owner.account().getMobile(), changed));
        assertEquals("PASSENGER", owner.api().get("/auth/me").get("role").asText());
    }
    @Test void profileCannotPromoteRoleOrChangeUnverifiedSignInNumber() throws Exception {
        var owner = session();
        var saved = owner.api().request("PUT", "/auth/profile", Map.of("name", "New display name",
            "role", "ADMIN", "mobile", "09990009999", "id", 1), 200);
        assertEquals("New display name", saved.get("name").asText());
        assertEquals("PASSENGER", saved.get("role").asText());
        assertEquals(owner.account().getMobile(), saved.get("mobile").asText());
        assertEquals(owner.account().getId().longValue(), saved.get("id").asLong());
    }
}
