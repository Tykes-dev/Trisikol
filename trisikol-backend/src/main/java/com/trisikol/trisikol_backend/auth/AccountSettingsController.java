package com.trisikol.trisikol_backend.auth;

import java.security.Principal;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;

@RestController @RequestMapping("/api/auth")
public class AccountSettingsController {
    private final AccountAvatarService avatars;
    private final AccountService accounts;
    public AccountSettingsController(AccountAvatarService avatars, AccountService accounts) {
        this.avatars = avatars; this.accounts = accounts;
    }
    @GetMapping("/avatar") public ResponseEntity<byte[]> avatar(Principal principal) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff").body(avatars.get(principal.getName()));
    }
    @PutMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AccountService.View upload(Principal principal, @RequestParam("image") MultipartFile image) {
        return avatars.save(principal.getName(), image);
    }
    @DeleteMapping("/avatar") public AccountService.View remove(Principal principal) { return avatars.remove(principal.getName()); }
    public record PasswordInput(String currentPassword, String newPassword) {}
    @PostMapping("/password") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(Principal principal, @RequestBody PasswordInput input, HttpServletRequest request) {
        if (input == null) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide current and new passwords.");
        accounts.changePassword(principal.getName(), input.currentPassword(), input.newPassword());
        var session = request.getSession(false); if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
    }
}
