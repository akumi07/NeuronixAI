package com.neuronix.user;

import com.neuronix.user.dto.DeleteDataRequest;
import com.neuronix.user.dto.UserResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Users can only see themselves. Accounts are created through /api/v1/auth/register. */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserDataService userDataService;

    @GetMapping("/me")
    public UserResponse getCurrentUser(Authentication authentication) {
        return userService.getUserByEmail(authentication.getName());
    }

    /** Deletes all chats, documents, knowledge bases and notifications. The account stays. */
    @DeleteMapping("/me/data")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteData(@Valid @RequestBody DeleteDataRequest request) {
        userDataService.deleteAll(request.password());
    }
}
