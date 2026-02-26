package com.aibank.service;

import com.aibank.dto.UserRegistrationDto;
import com.aibank.model.User;
import com.aibank.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserService implements UserDetailsService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.banking.max-failed-login-attempts}")
    private int maxFailedLoginAttempts;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));
    }

    @Transactional
    public User registerUser(UserRegistrationDto registrationDto) {
        if (userRepository.existsByUsername(registrationDto.getUsername())) {
            throw new RuntimeException("Username already exists");
        }

        if (userRepository.existsByEmail(registrationDto.getEmail())) {
            throw new RuntimeException("Email already exists");
        }

        User user = User.builder()
                .username(registrationDto.getUsername())
                .email(registrationDto.getEmail())
                .password(passwordEncoder.encode(registrationDto.getPassword()))
                .firstName(registrationDto.getFirstName())
                .lastName(registrationDto.getLastName())
                .phoneNumber(registrationDto.getPhoneNumber())
                .dateOfBirth(registrationDto.getDateOfBirth())
                .role(User.Role.CUSTOMER)
                .enabled(true)
                .accountNonExpired(true)
                .accountNonLocked(true)
                .credentialsNonExpired(true)
                .build();

        User savedUser = userRepository.save(user);
        log.info("User registered successfully: {}", savedUser.getUsername());
        return savedUser;
    }

    public Optional<User> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmail(email);
    }

    @Transactional
    public void recordFailedLogin(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        int failedAttempts = user.getFailedLoginAttempts() + 1;
        userRepository.updateFailedLoginAttempts(userId, failedAttempts);

        if (failedAttempts >= maxFailedLoginAttempts) {
            userRepository.updateAccountLockStatus(userId, false);
            log.warn("Account locked due to too many failed login attempts: {}", user.getUsername());
        }
    }

    @Transactional
    public void recordSuccessfulLogin(Long userId) {
        userRepository.updateFailedLoginAttempts(userId, 0);
        userRepository.updateLastLogin(userId, LocalDateTime.now());
    }

    @Transactional
    public void unlockAccount(Long userId) {
        userRepository.updateAccountLockStatus(userId, true);
        userRepository.updateFailedLoginAttempts(userId, 0);
        log.info("Account unlocked: {}", userId);
    }
}