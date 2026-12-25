package com.neuronix.user;

import com.neuronix.exception.EmailAlreadyExistsException;
import com.neuronix.exception.UserNotFoundException;
import com.neuronix.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    /** An account that was never verified can be registered again: nobody has proved they own the address. */
    public User createUser(String email, String password, boolean verified) {
        User user = userRepository.findByEmail(email).orElseGet(User::new);
        if (user.getId() != null && user.isEmailVerified()) {
            throw new EmailAlreadyExistsException("Email is already registered");
        }
        User account = user.getId() != null ? user : new User(email, "");
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setEmailVerified(verified);
        return userRepository.save(account);
    }

    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmail(email);
    }

    public UserResponse getUserByEmail(String email) {
        return toResponse(findUser(email));
    }

    public void updatePassword(User user, String newPassword) {
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    public boolean hasPassword(User user, String password) {
        return passwordEncoder.matches(password, user.getPasswordHash());
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
    }

    private static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getCreatedAt());
    }
}
