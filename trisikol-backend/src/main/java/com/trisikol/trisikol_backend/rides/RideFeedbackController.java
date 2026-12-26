package com.trisikol.trisikol_backend.rides;

import com.trisikol.trisikol_backend.auth.AccountService;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/passenger")
public class RideFeedbackController {
    private final RideFeedbackService feedback;
    private final AccountService accounts;
    public RideFeedbackController(RideFeedbackService feedback, AccountService accounts) {
        this.feedback = feedback; this.accounts = accounts;
    }
    @GetMapping("/ratings/pending") public List<RideFeedbackService.Pending> pending(Principal principal) {
        return feedback.pending(accounts.current(principal.getName()));
    }
    @PostMapping("/rides/{id}/rating") public RideFeedbackService.View save(Principal principal,
            @PathVariable Long id, @RequestBody RideFeedbackService.Input input) {
        return feedback.save(accounts.current(principal.getName()), id, input);
    }
}
