package com.ikhsan.sakuin.user.service;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.audit.service.IAudit;
import com.ikhsan.sakuin.enumerate.AuditAction;
import com.ikhsan.sakuin.user.dto.req.EditRequestDto;
import com.ikhsan.sakuin.user.dto.res.UserResponse;
import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.user.repo.UserRepository;

@Service
public class UserService implements IUser {

    private final UserRepository userRepository;
    private final IAudit audit;

    public UserService(UserRepository userRepository, IAudit audit) {
        this.userRepository = userRepository;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(UUID userId) {

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + userId));

        return UserResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .phoneNumber(user.getPhoneNumber())
                .role(user.getRole().name())
                .build();

    }

    @Transactional(readOnly = true)
    public UserResponse getUserByUsername(String username) {

        UserEntity user = userRepository.findFirstByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found: " + username));

        return UserResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .phoneNumber(user.getPhoneNumber())
                .role(user.getRole().name())
                .build();

    }

    @Transactional
    public UserResponse updateUser(UUID userId, EditRequestDto request) {

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found!"));

        if (userRepository.existsByUsernameAndIdNot(request.getUsername(), userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "username already exists!");
        }

        if (userRepository.existsByEmailAndIdNot(request.getEmail(), userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "email already exists!");
        }

        if (request.getPhoneNumber() != null) {
            String normalizedPhone = request.getPhoneNumber().isBlank() ? null : request.getPhoneNumber().trim();
            if (normalizedPhone != null && userRepository.existsByPhoneNumberAndIdNot(normalizedPhone, userId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "phone number already exists!");
            }
            user.setPhoneNumber(normalizedPhone);
        }

        user.setUsername(request.getUsername());
        user.setName(request.getName());
        user.setEmail(request.getEmail());

        userRepository.save(user);
        audit.record(userId, AuditAction.PROFILE_UPDATE, "USER", userId, Map.of("username", user.getUsername()));

        return UserResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .phoneNumber(user.getPhoneNumber())
                .role(user.getRole().name())
                .build();
    }
}
