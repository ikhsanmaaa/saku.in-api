package com.ikhsan.sakuin.auth.service;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.audit.service.IAudit;
import com.ikhsan.sakuin.auth.dto.req.ChangePasswordRequest;
import com.ikhsan.sakuin.auth.dto.req.LoginRequest;
import com.ikhsan.sakuin.auth.dto.req.RefreshTokenRequest;
import com.ikhsan.sakuin.auth.dto.req.RegisterUserRequest;
import com.ikhsan.sakuin.auth.dto.res.TokenResponse;
import com.ikhsan.sakuin.auth.security.JwtService;
import com.ikhsan.sakuin.auth.session.entity.SessionEntity;
import com.ikhsan.sakuin.auth.session.service.SessionService;
import com.ikhsan.sakuin.enumerate.AuditAction;
import com.ikhsan.sakuin.enumerate.Role;
import com.ikhsan.sakuin.user.dto.res.UserResponse;
import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.user.repo.UserRepository;
import com.ikhsan.sakuin.wallet.service.IWallet;

@Service
public class AuthService implements IAuth {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SessionService sessionService;
    private final IWallet walletService;
    private final IAudit audit;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
            SessionService sessionService, IWallet walletService, IAudit audit) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.sessionService = sessionService;
        this.walletService = walletService;
        this.audit = audit;
    }

    @Transactional
    public UserResponse register(RegisterUserRequest request) {

        if (userRepository.existsByUsername(request.getUsername())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "username already exists");
        }

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "email already exists");
        }

        if (request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank()
                && userRepository.existsByPhoneNumber(request.getPhoneNumber())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "phone number already exists");
        }

        var user = new UserEntity();

        user.setUsername(request.getUsername());
        user.setName(request.getName());
        user.setEmail(request.getEmail());
        user.setPhoneNumber(request.getPhoneNumber());
        user.setRole(Role.USER);
        user.setPassword(passwordEncoder.encode(request.getPassword()));

        userRepository.save(user);

        walletService.createWallet(user);

        return UserResponse.builder().username(user.getUsername()).email(user.getEmail())
                .phoneNumber(user.getPhoneNumber()).build();
    }

    @Transactional
    public TokenResponse login(LoginRequest request) {

        UserEntity user = userRepository.findFirstByUsername(request.getUsername()).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "username or password is invalid"));

        boolean isPasswordMatch = passwordEncoder.matches(request.getPassword(), user.getPassword());
        if (!isPasswordMatch) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "username or password is invalid");
        }

        SessionEntity session = sessionService.createSession(user);

        String accessToken = jwtService.generateAccessToken(user.getId(), user.getRole().name(), session.getId());
        String refreshToken = jwtService.generateRefreshToken(user.getId(), session.getId());

        audit.record(user.getId(), AuditAction.LOGIN, "SESSION", session.getId(), Map.of("username", user.getUsername()));

        return TokenResponse.builder().accessToken(accessToken)
                .refreshToken(refreshToken).build();

    }

    @Transactional
    public void logout(UUID sessionId) {
        sessionService.revokeSession(sessionId);
        audit.record(null, AuditAction.LOGOUT, "SESSION", sessionId, null);
    }

    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not Found!"));
        boolean isPasswordMatch = passwordEncoder.matches(request.getOldPassword(), user.getPassword());
        if (!isPasswordMatch) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "password is invalid!");
        }

        if (Objects.equals(request.getNewPassword(), request.getNewConfirmPassword())) {
            String hashNewPassword = passwordEncoder.encode(request.getNewPassword());
            user.setPassword(hashNewPassword);
            userRepository.save(user);
            audit.record(userId, AuditAction.PASSWORD_CHANGE, "USER", userId, null);
        } else {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "new password didnt match");
        }

    }

    @Transactional
    public TokenResponse refresh(RefreshTokenRequest request) {

        String refreshToken = request.getRefreshToken();

        if (!jwtService.isValid(refreshToken)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "refresh token is invalid!");
        }

        if (!jwtService.isRefreshToken(refreshToken)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "refresh token is invalid!");
        }

        UUID sessionId = UUID.fromString(jwtService.extractSessionId(refreshToken));

        if (!sessionService.isSessionValid(sessionId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "session is expired!");
        }

        UUID userId = UUID.fromString(jwtService.extractSubject(refreshToken));

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "user not found!"));

        // ADJ-08: rotasi refresh token — revoke sesi lama dan terbitkan sesi baru
        sessionService.revokeSession(sessionId);
        SessionEntity rotatedSession = sessionService.createSession(user);

        String accessToken = jwtService.generateAccessToken(user.getId(), user.getRole().name(), rotatedSession.getId());
        String newRefreshToken = jwtService.generateRefreshToken(user.getId(), rotatedSession.getId());

        return TokenResponse.builder()
                .accessToken(accessToken)
                .refreshToken(newRefreshToken)
                .build();

    }
}
