package com.ikhsan.sakuin.user.service;

import java.util.UUID;

import com.ikhsan.sakuin.user.dto.req.EditRequestDto;
import com.ikhsan.sakuin.user.dto.res.UserResponse;

public interface IUser {

    UserResponse getUserById(UUID userId);

    UserResponse getUserByUsername(String username);

    UserResponse updateUser(UUID userId, EditRequestDto request);
}
