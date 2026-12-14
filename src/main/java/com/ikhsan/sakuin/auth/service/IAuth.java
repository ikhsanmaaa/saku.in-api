package com.ikhsan.sakuin.auth.service;

import java.util.UUID;

import com.ikhsan.sakuin.auth.dto.req.ChangePasswordRequest;
import com.ikhsan.sakuin.auth.dto.req.LoginRequest;
import com.ikhsan.sakuin.auth.dto.req.RefreshTokenRequest;
import com.ikhsan.sakuin.auth.dto.req.RegisterUserRequest;
import com.ikhsan.sakuin.auth.dto.res.TokenResponse;
import com.ikhsan.sakuin.user.dto.res.UserResponse;

public interface IAuth {

    UserResponse register(RegisterUserRequest registerUserRequest);

    TokenResponse login(LoginRequest loginRequestDto);

    void logout(UUID sessionId);

    void changePassword(UUID userId, ChangePasswordRequest request);

    TokenResponse refresh(RefreshTokenRequest request);
}
