package com.ikhsan.sakuin.auth.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.ikhsan.sakuin.auth.dto.req.ChangePasswordRequest;
import com.ikhsan.sakuin.auth.dto.req.LoginRequest;
import com.ikhsan.sakuin.auth.dto.req.RefreshTokenRequest;
import com.ikhsan.sakuin.auth.dto.req.RegisterUserRequest;
import com.ikhsan.sakuin.auth.dto.res.TokenResponse;
import com.ikhsan.sakuin.auth.service.AuthService;
import com.ikhsan.sakuin.common.dto.WebResponse;
import com.ikhsan.sakuin.user.dto.res.UserResponse;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Auth", description = "User management APIs")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping(path = "/register", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<UserResponse> register(@Valid @RequestBody RegisterUserRequest request) {
        UserResponse userResponse = authService.register(request);
        return WebResponse.<UserResponse>builder().data(userResponse).build();
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        TokenResponse tokenResponse = authService.login(request);
        return WebResponse.<TokenResponse>builder().data(tokenResponse).build();
    }

    @PostMapping(path = "/logout")
    @ResponseStatus(code = HttpStatus.NO_CONTENT)
    public void logout(Authentication authentication) {
        UUID sessionId = (UUID) authentication.getDetails();
        authService.logout(sessionId);
    }

    @PostMapping(path = "/change-password")
    @ResponseStatus(code = HttpStatus.NO_CONTENT)
    public void changePassword(Authentication authentication, @Valid @RequestBody ChangePasswordRequest request) {
        UUID userId = (UUID) authentication.getPrincipal();
        authService.changePassword(userId, request);
    }

    @PostMapping(path = "/refresh")
    public WebResponse<TokenResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        TokenResponse tokenResponse = authService.refresh(request);
        return WebResponse.<TokenResponse>builder().data(tokenResponse).build();
    }
}
