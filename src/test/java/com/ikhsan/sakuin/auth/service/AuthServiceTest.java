package com.ikhsan.sakuin.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.audit.service.IAudit;
import com.ikhsan.sakuin.auth.dto.req.LoginRequest;
import com.ikhsan.sakuin.auth.dto.req.RegisterUserRequest;
import com.ikhsan.sakuin.auth.dto.res.TokenResponse;
import com.ikhsan.sakuin.auth.security.JwtService;
import com.ikhsan.sakuin.auth.session.entity.SessionEntity;
import com.ikhsan.sakuin.auth.session.service.SessionService;
import com.ikhsan.sakuin.enumerate.Role;
import com.ikhsan.sakuin.user.dto.res.UserResponse;
import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.user.repo.UserRepository;

import com.ikhsan.sakuin.auth.dto.req.RefreshTokenRequest;
import com.ikhsan.sakuin.wallet.service.IWallet;

class AuthServiceTest {

        @Mock
        private UserRepository userRepository;

        @Mock
        private PasswordEncoder passwordEncoder;

        @Mock
        private JwtService jwtService;

        @Mock
        private SessionService sessionService;

        @Mock
        private IWallet walletService;

        @Mock
        private IAudit audit;

        private AuthService authService;

        @BeforeEach
        void setUp() {
                MockitoAnnotations.openMocks(this);

                authService = new AuthService(
                                userRepository,
                                passwordEncoder,
                                jwtService,
                                sessionService,
                                walletService,
                                audit);
        }

        @Test
        void login_shouldReturnTokens_whenCredentialsAreValid() {

                // Arrange
                UUID userId = UUID.randomUUID();
                UUID sessionId = UUID.randomUUID();

                LoginRequest request = new LoginRequest();
                request.setUsername("john");
                request.setPassword("password123");

                UserEntity user = new UserEntity();
                user.setId(userId);
                user.setUsername("john");
                user.setPassword("encoded-password");
                user.setRole(Role.USER);

                SessionEntity session = new SessionEntity();
                session.setId(sessionId);
                session.setUser(user);

                when(userRepository.findFirstByUsername("john"))
                                .thenReturn(Optional.of(user));

                when(passwordEncoder.matches(
                                "password123",
                                "encoded-password"))
                                .thenReturn(true);

                when(sessionService.createSession(user))
                                .thenReturn(session);

                when(jwtService.generateAccessToken(
                                userId,
                                "USER",
                                sessionId))
                                .thenReturn("access-token");

                when(jwtService.generateRefreshToken(
                                userId,
                                sessionId))
                                .thenReturn("refresh-token");

                // Act
                TokenResponse response = authService.login(request);

                // Assert
                assertNotNull(response);

                assertEquals(
                                "access-token",
                                response.getAccessToken());

                assertEquals(
                                "refresh-token",
                                response.getRefreshToken());

                verify(sessionService)
                                .createSession(user);

                verify(jwtService)
                                .generateAccessToken(
                                                userId,
                                                "USER",
                                                sessionId);

                verify(jwtService)
                                .generateRefreshToken(
                                                userId,
                                                sessionId);
        }

        @Test
        void login_shouldNotCreateSession_whenUsernameDoesNotExist() {

                // Arrange
                LoginRequest request = new LoginRequest();
                request.setUsername("unknown");
                request.setPassword("password123");

                when(userRepository.findFirstByUsername("unknown"))
                                .thenReturn(Optional.empty());

                // Act & Assert
                assertThrows(
                                ResponseStatusException.class,
                                () -> authService.login(request));

                verify(sessionService, never())
                                .createSession(any());

                verify(jwtService, never())
                                .generateAccessToken(
                                                any(),
                                                any(),
                                                any());

                verify(jwtService, never())
                                .generateRefreshToken(
                                                any(),
                                                any());
        }

        @Test
        void login_shouldNotCreateSession_whenPasswordIsInvalid() {

                // Arrange
                LoginRequest request = new LoginRequest();
                request.setUsername("john");
                request.setPassword("wrong-password");

                UserEntity user = new UserEntity();
                user.setUsername("john");
                user.setPassword("encoded-password");

                when(userRepository.findFirstByUsername("john"))
                                .thenReturn(Optional.of(user));

                when(passwordEncoder.matches(
                                "wrong-password",
                                "encoded-password"))
                                .thenReturn(false);

                // Act & Assert
                assertThrows(
                                ResponseStatusException.class,
                                () -> authService.login(request));

                verify(sessionService, never())
                                .createSession(any());

                verify(jwtService, never())
                                .generateAccessToken(
                                                any(),
                                                any(),
                                                any());

                verify(jwtService, never())
                                .generateRefreshToken(
                                                any(),
                                                any());
        }

        @Test
        void logout_shouldRevokeSession() {

                // Arrange
                UUID sessionId = UUID.randomUUID();

                // Act
                authService.logout(sessionId);

                // Assert
                verify(sessionService)
                                .revokeSession(sessionId);
        }

        @Test
        void refresh_shouldReturnNewAccessToken_whenRefreshTokenIsValid() {

                // Arrange
                UUID userId = UUID.randomUUID();
                UUID sessionId = UUID.randomUUID();

                String refreshToken = "valid-refresh-token";
                String newAccessToken = "new-access-token";

                RefreshTokenRequest request = new RefreshTokenRequest();
                request.setRefreshToken(refreshToken);

                UserEntity user = new UserEntity();
                user.setId(userId);
                user.setRole(Role.USER);

                when(jwtService.isValid(refreshToken))
                                .thenReturn(true);

                when(jwtService.isRefreshToken(refreshToken))
                                .thenReturn(true);

                when(jwtService.extractSessionId(refreshToken))
                                .thenReturn(sessionId.toString());

                when(jwtService.extractSubject(refreshToken))
                                .thenReturn(userId.toString());

                when(userRepository.findById(userId))
                                .thenReturn(Optional.of(user));

                UUID rotatedSessionId = UUID.randomUUID();
                SessionEntity rotatedSession = new SessionEntity();
                rotatedSession.setId(rotatedSessionId);
                when(sessionService.rotateSession(sessionId, user))
                                .thenReturn(rotatedSession);

                when(jwtService.generateAccessToken(
                                userId,
                                "USER",
                                rotatedSessionId))
                                .thenReturn(newAccessToken);

                when(jwtService.generateRefreshToken(userId, rotatedSessionId))
                                .thenReturn("rotated-refresh-token");

                // Act
                TokenResponse response = authService.refresh(request);

                // Assert
                assertNotNull(response);

                assertEquals(
                                newAccessToken,
                                response.getAccessToken());
                assertEquals("rotated-refresh-token", response.getRefreshToken());
                verify(sessionService).rotateSession(sessionId, user);

                verify(jwtService)
                                .isValid(refreshToken);

                verify(jwtService)
                                .isRefreshToken(refreshToken);

                verify(userRepository)
                                .findById(userId);

                verify(jwtService)
                                .generateAccessToken(
                                                userId,
                                                "USER",
                                                rotatedSessionId);
        }

        @Test
        void refresh_shouldThrowUnauthorized_whenRefreshTokenIsInvalid() {

                // Arrange
                String refreshToken = "invalid-refresh-token";

                RefreshTokenRequest request = new RefreshTokenRequest();
                request.setRefreshToken(refreshToken);

                when(jwtService.isValid(refreshToken))
                                .thenReturn(false);

                // Act & Assert
                ResponseStatusException exception = assertThrows(
                                ResponseStatusException.class,
                                () -> authService.refresh(request));

                assertEquals(
                                HttpStatus.UNAUTHORIZED,
                                exception.getStatusCode());

                verify(jwtService)
                                .isValid(refreshToken);

                verify(jwtService, never())
                                .isRefreshToken(any());

                verify(sessionService, never())
                                .isSessionValid(any());

                verify(userRepository, never())
                                .findById(any());

                verify(jwtService, never())
                                .generateAccessToken(
                                                any(),
                                                any(),
                                                any());
        }

        @Test
        void refresh_shouldThrowUnauthorized_whenTokenIsNotRefreshToken() {

                // Arrange
                String accessToken = "valid-access-token";

                RefreshTokenRequest request = new RefreshTokenRequest();
                request.setRefreshToken(accessToken);

                when(jwtService.isValid(accessToken))
                                .thenReturn(true);

                when(jwtService.isRefreshToken(accessToken))
                                .thenReturn(false);

                // Act & Assert
                ResponseStatusException exception = assertThrows(
                                ResponseStatusException.class,
                                () -> authService.refresh(request));

                assertEquals(
                                HttpStatus.UNAUTHORIZED,
                                exception.getStatusCode());

                verify(jwtService)
                                .isValid(accessToken);

                verify(jwtService)
                                .isRefreshToken(accessToken);

                verify(sessionService, never())
                                .isSessionValid(any());

                verify(userRepository, never())
                                .findById(any());

                verify(jwtService, never())
                                .generateAccessToken(
                                                any(),
                                                any(),
                                                any());
        }

        @Test
        void refresh_shouldThrowUnauthorized_whenSessionIsInvalid() {

                // Arrange
                UUID userId = UUID.randomUUID();
                UUID sessionId = UUID.randomUUID();
                UserEntity user = new UserEntity();
                user.setId(userId);

                String refreshToken = "valid-refresh-token";

                RefreshTokenRequest request = new RefreshTokenRequest();
                request.setRefreshToken(refreshToken);

                when(jwtService.isValid(refreshToken))
                                .thenReturn(true);

                when(jwtService.isRefreshToken(refreshToken))
                                .thenReturn(true);

                when(jwtService.extractSessionId(refreshToken))
                                .thenReturn(sessionId.toString());

                when(jwtService.extractSubject(refreshToken))
                                .thenReturn(userId.toString());

                when(userRepository.findById(userId))
                                .thenReturn(Optional.of(user));

                when(sessionService.rotateSession(sessionId, user))
                                .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "session is expired!"));

                // Act & Assert
                ResponseStatusException exception = assertThrows(
                                ResponseStatusException.class,
                                () -> authService.refresh(request));

                assertEquals(
                                HttpStatus.UNAUTHORIZED,
                                exception.getStatusCode());

                verify(sessionService)
                                .rotateSession(sessionId, user);

                verify(jwtService, never())
                                .generateAccessToken(
                                                any(),
                                                any(),
                                                any());
        }

        @Test
        void refresh_shouldThrowUnauthorized_whenUserDoesNotExist() {

                // Arrange
                UUID userId = UUID.randomUUID();
                UUID sessionId = UUID.randomUUID();

                String refreshToken = "valid-refresh-token";

                RefreshTokenRequest request = new RefreshTokenRequest();
                request.setRefreshToken(refreshToken);

                when(jwtService.isValid(refreshToken))
                                .thenReturn(true);

                when(jwtService.isRefreshToken(refreshToken))
                                .thenReturn(true);

                when(jwtService.extractSessionId(refreshToken))
                                .thenReturn(sessionId.toString());

                when(jwtService.extractSubject(refreshToken))
                                .thenReturn(userId.toString());

                when(userRepository.findById(userId))
                                .thenReturn(Optional.empty());

                // Act & Assert
                ResponseStatusException exception = assertThrows(
                                ResponseStatusException.class,
                                () -> authService.refresh(request));

                assertEquals(
                                HttpStatus.UNAUTHORIZED,
                                exception.getStatusCode());

                verify(userRepository)
                                .findById(userId);

                verify(sessionService, never())
                                .rotateSession(any(), any());

                verify(jwtService, never())
                                .generateAccessToken(
                                                any(),
                                                any(),
                                                any());
        }

        @Test
        void register_shouldPersistUserAndCreateWallet_whenRequestIsValid() {

                // Arrange
                RegisterUserRequest request = RegisterUserRequest.builder()
                                .username("johndoe")
                                .name("John Doe")
                                .email("john@mail.com")
                                .phoneNumber("08123456789")
                                .password("Password1")
                                .build();

                when(userRepository.existsByUsername("johndoe")).thenReturn(false);
                when(userRepository.existsByEmail("john@mail.com")).thenReturn(false);
                when(userRepository.existsByPhoneNumber("08123456789")).thenReturn(false);
                when(passwordEncoder.encode("Password1")).thenReturn("encoded-password");

                // Act
                UserResponse response = authService.register(request);

                // Assert
                assertNotNull(response);
                assertEquals("johndoe", response.getUsername());
                assertEquals("john@mail.com", response.getEmail());
                assertEquals("08123456789", response.getPhoneNumber());

                verify(userRepository).save(any(UserEntity.class));
                verify(walletService).createWallet(any(UserEntity.class));
        }

        @Test
        void register_shouldThrowConflict_whenUsernameExists() {

                // Arrange
                RegisterUserRequest request = RegisterUserRequest.builder()
                                .username("johndoe")
                                .name("John Doe")
                                .email("john@mail.com")
                                .password("Password1")
                                .build();

                when(userRepository.existsByUsername("johndoe")).thenReturn(true);

                // Act & Assert
                ResponseStatusException exception = assertThrows(
                                ResponseStatusException.class,
                                () -> authService.register(request));

                assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

                verify(userRepository, never()).save(any(UserEntity.class));
                verify(walletService, never()).createWallet(any(UserEntity.class));
        }

        @Test
        void register_shouldThrowConflict_whenEmailExists() {

                // Arrange
                RegisterUserRequest request = RegisterUserRequest.builder()
                                .username("johndoe")
                                .name("John Doe")
                                .email("john@mail.com")
                                .password("Password1")
                                .build();

                when(userRepository.existsByUsername("johndoe")).thenReturn(false);
                when(userRepository.existsByEmail("john@mail.com")).thenReturn(true);

                // Act & Assert
                ResponseStatusException exception = assertThrows(
                                ResponseStatusException.class,
                                () -> authService.register(request));

                assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

                verify(userRepository, never()).save(any(UserEntity.class));
                verify(walletService, never()).createWallet(any(UserEntity.class));
        }

        @Test
        void register_shouldThrowConflict_whenPhoneNumberExists() {

                // Arrange
                RegisterUserRequest request = RegisterUserRequest.builder()
                                .username("johndoe")
                                .name("John Doe")
                                .email("john@mail.com")
                                .phoneNumber("08123456789")
                                .password("Password1")
                                .build();

                when(userRepository.existsByUsername("johndoe")).thenReturn(false);
                when(userRepository.existsByEmail("john@mail.com")).thenReturn(false);
                when(userRepository.existsByPhoneNumber("08123456789")).thenReturn(true);

                // Act & Assert
                ResponseStatusException exception = assertThrows(
                                ResponseStatusException.class,
                                () -> authService.register(request));

                assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

                verify(userRepository, never()).save(any(UserEntity.class));
                verify(walletService, never()).createWallet(any(UserEntity.class));
        }

        @Test
        void register_shouldNormalizeBlankPhoneNumberToNull() {
                RegisterUserRequest request = RegisterUserRequest.builder()
                                .username("blankphone")
                                .name("Blank Phone")
                                .email("blank@mail.com")
                                .phoneNumber("   ")
                                .password("Password1")
                                .build();

                when(userRepository.existsByUsername("blankphone")).thenReturn(false);
                when(userRepository.existsByEmail("blank@mail.com")).thenReturn(false);
                when(passwordEncoder.encode("Password1")).thenReturn("encoded-password");

                UserResponse response = authService.register(request);

                assertEquals(null, response.getPhoneNumber());
                verify(userRepository, never()).existsByPhoneNumber(any());
                verify(userRepository).save(any(UserEntity.class));
        }

}