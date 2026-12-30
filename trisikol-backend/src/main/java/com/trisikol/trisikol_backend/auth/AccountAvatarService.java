package com.trisikol.trisikol_backend.auth;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.time.Instant;
import javax.imageio.ImageIO;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;

@Service @Transactional
public class AccountAvatarService {
    private final AccountRepository accounts;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    public AccountAvatarService(AccountRepository accounts, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.accounts = accounts; this.jdbc = jdbc;
    }
    static byte[] normalize(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > 524288) throw bad();
        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(file.getBytes()))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw bad();
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!format.equalsIgnoreCase("JPEG") && !format.equalsIgnoreCase("PNG")) throw bad();
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 2048 || height > 2048) throw bad();
                var original = reader.read(0);
                var clean = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
                var graphics = clean.createGraphics();
                try {
                    graphics.setColor(Color.WHITE); graphics.fillRect(0, 0, 256, 256);
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    int side = Math.min(width, height);
                    graphics.drawImage(original, 0, 0, 256, 256, (width-side)/2, (height-side)/2,
                        (width+side)/2, (height+side)/2, null);
                } finally { graphics.dispose(); }
                var output = new ByteArrayOutputStream();
                if (!ImageIO.write(clean, "JPEG", output) || output.size() > 60000) throw bad();
                return output.toByteArray(); // Fresh JPEG: no source EXIF/GPS or executable SVG content.
            } finally { reader.dispose(); }
        } catch (ResponseStatusException error) { throw error; }
        catch (Exception error) { throw bad(); }
    }
    public AccountService.View save(String mobile, MultipartFile file) {
        byte[] image = normalize(file);
        var account = accounts.lockByMobile(mobile).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (jdbc.update("UPDATE account_avatars SET image_data = ? WHERE account_id = ?", image, account.getId()) == 0) {
            jdbc.update("INSERT INTO account_avatars (account_id, image_data) VALUES (?, ?)", account.getId(), image);
        }
        account.avatarChanged(Instant.now()); return AccountService.View.of(accounts.saveAndFlush(account));
    }
    public AccountService.View remove(String mobile) {
        var account = accounts.lockByMobile(mobile).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        jdbc.update("DELETE FROM account_avatars WHERE account_id = ?", account.getId()); account.avatarChanged(null);
        return AccountService.View.of(accounts.saveAndFlush(account));
    }
    @Transactional(readOnly = true)
    public byte[] get(String mobile) {
        var account = accounts.findByMobile(mobile).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return jdbc.query("SELECT image_data FROM account_avatars WHERE account_id = ?",
                (rows, index) -> rows.getBytes(1), account.getId()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    private static ResponseStatusException bad() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a valid JPEG or PNG, at most 512 KB and 2048 × 2048 pixels.");
    }
}
