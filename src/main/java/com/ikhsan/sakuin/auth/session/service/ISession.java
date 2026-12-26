package com.ikhsan.sakuin.auth.session.service;

import java.util.UUID;

import com.ikhsan.sakuin.auth.session.entity.SessionEntity;
import com.ikhsan.sakuin.user.entity.UserEntity;

public interface ISession {

    public SessionEntity createSession(UserEntity user);

    public SessionEntity rotateSession(UUID sessionId, UserEntity user);

    public boolean isSessionValid(UUID sessionId);

    public void revokeSession(UUID sessionId);

    public void revokeAllSessionsByUserId(UUID userId);

    public void updateActivity(UUID sessionId);

}
