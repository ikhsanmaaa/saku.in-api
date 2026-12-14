package com.ikhsan.sakuin.user.controller;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ikhsan.sakuin.auth.session.annotation.SessionActivity;
import com.ikhsan.sakuin.common.dto.WebResponse;
import com.ikhsan.sakuin.user.dto.req.EditRequestDto;
import com.ikhsan.sakuin.user.dto.res.UserResponse;
import com.ikhsan.sakuin.user.service.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "Users", description = "User management APIs")
@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @SessionActivity
    @Operation(summary = "Get current user", description = "Returns user information")
    @GetMapping(path = "/me", produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<UserResponse> getCurrentUser(Authentication authentication) {

        UUID userId = (UUID) authentication.getPrincipal();

        UserResponse userResponse = userService.getUserById(userId);
        return WebResponse.<UserResponse>builder().data(userResponse).build();
    }


    @SessionActivity
    @Operation(summary = "Update current user", description = "Update user profile")
    @PutMapping(path = "/me", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<UserResponse> updateUser(Authentication authentication,
            @Valid @RequestBody EditRequestDto request) {
        UUID userId = (UUID) authentication.getPrincipal();

        UserResponse userResponse = userService.updateUser(userId, request);

        return WebResponse.<UserResponse>builder().data(userResponse).build();
    }
}
