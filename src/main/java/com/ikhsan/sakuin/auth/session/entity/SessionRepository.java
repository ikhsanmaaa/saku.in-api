package com.ikhsan.sakuin.auth.session.entity;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionRepository extends JpaRepository<SessionEntity, UUID> {

    List<SessionEntity> findByUserIdAndRevokedAtIsNull(UUID userId);
}
