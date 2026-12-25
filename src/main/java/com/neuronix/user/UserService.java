package com.neuronix.user;

import com.neuronix.exception.EmailAlreadyExistsException;
import com.neuronix.exception.UserNotFoundException;
import com.neuronix.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserResponse createUser(String email, String password) {
        if (userRepository.findByEmail(email).isPresent()) {
            throw new EmailAlreadyExistsException("Email is already registered");
        }
        return toResponse(userRepository.save(new User(email, passwordEncoder.encode(password))));
    }

    public UserResponse getUserByEmail(String email) {
        return toResponse(findUser(email));
    }

    public void updatePassword(String email, String newPassword) {
        User user = findUser(email);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
    }

    private static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getCreatedAt());
    }
}
