package com.neuronix.usage;

import com.neuronix.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/usage")
@RequiredArgsConstructor
class UsageController {

    private final UsageService usage;
    private final CurrentUserService currentUser;

    /** Tokens and messages of the last 24 hours, and the number of stored documents. */
    @GetMapping
    UsageService.UsageResponse get() {
        return usage.get(currentUser.getCurrentUser().getId());
    }
}
