package com.ikhsan.sakuin.common.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Collections;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@WebMvcTest
@AutoConfigureMockMvc(addFilters = false)
@ContextConfiguration(classes = {
        GlobalExceptionHandler.class,
        GlobalExceptionHandlerWebMvcTest.TestErrorController.class
})
class GlobalExceptionHandlerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void handleResponseStatusException_shouldReturnMappedStatusAndReason() throws Exception {
        mockMvc.perform(get("/test-errors/response-status"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors").value("conflict occurred"));
    }

    @Test
    void handleMethodArgumentNotValidException_shouldReturnBadRequestWithFieldErrors() throws Exception {
        mockMvc.perform(post("/test-errors/validation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors").value("title: title must not be blank"));
    }

    @Test
    void handleConstraintViolationException_shouldReturnBadRequest() throws Exception {
        mockMvc.perform(get("/test-errors/constraint-violation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors").value("constraint violation"));
    }

    @Test
    void handleIllegalArgumentException_shouldReturnBadRequest() throws Exception {
        mockMvc.perform(get("/test-errors/illegal-argument"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors").value("amount harus lebih besar dari 0"));
    }

    @Test
    void handleUsernameNotFoundException_shouldReturnNotFound() throws Exception {
        mockMvc.perform(get("/test-errors/user-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors").value("user not found"));
    }

    @Test
    void handleAccessDeniedException_shouldReturnForbidden() throws Exception {
        mockMvc.perform(get("/test-errors/access-denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors").value("Access denied"));
    }

    @Test
    void handleGenericException_shouldReturnInternalServerErrorWithoutStackTrace() throws Exception {
        mockMvc.perform(get("/test-errors/generic"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors").value("Internal server error"));
    }

    @Test
    void handleDateTimeParseException_shouldReturnBadRequest() throws Exception {
        mockMvc.perform(get("/test-errors/date-parse"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").value("Format tanggal/waktu tidak valid"));
    }

    @Test
    void handleHttpMessageNotReadableException_shouldReturnBadRequest() throws Exception {
        mockMvc.perform(post("/test-errors/validation")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{malformed json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").value("Format request body tidak valid"));
    }

    @Test
    void handleMethodArgumentTypeMismatchException_shouldReturnBadRequest() throws Exception {
        mockMvc.perform(get("/test-errors/uuid/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").value("Parameter tidak valid: id"));
    }

    @Test
    void handleDataIntegrityViolationException_shouldReturnConflict() throws Exception {
        mockMvc.perform(get("/test-errors/data-integrity"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("Konflik integritas data"));
    }

    @Test
    void handlePessimisticLockingFailureException_shouldReturnConflict() throws Exception {
        mockMvc.perform(get("/test-errors/lock-timeout"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors").value("Resource sedang diproses oleh permintaan lain, silakan coba lagi"));
    }

    @RestController
    static class TestErrorController {

        @GetMapping("/test-errors/response-status")
        public void throwResponseStatus() {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "conflict occurred");
        }

        @PostMapping("/test-errors/validation")
        public void throwValidation(@Valid @RequestBody SampleRequest request) {
        }

        @GetMapping("/test-errors/constraint-violation")
        public void throwConstraintViolation() {
            throw new ConstraintViolationException("constraint violation", Collections.emptySet());
        }

        @GetMapping("/test-errors/illegal-argument")
        public void throwIllegalArgument() {
            throw new IllegalArgumentException("amount harus lebih besar dari 0");
        }

        @GetMapping("/test-errors/user-not-found")
        public void throwUsernameNotFound() {
            throw new UsernameNotFoundException("user not found");
        }

        @GetMapping("/test-errors/access-denied")
        public void throwAccessDenied() {
            throw new AccessDeniedException("Access denied");
        }

        @GetMapping("/test-errors/generic")
        public void throwGeneric() {
            throw new RuntimeException("fatal internal root cause");
        }

        @GetMapping("/test-errors/date-parse")
        public void throwDateParse() {
            Instant.parse("not-a-timestamp");
        }

        @GetMapping("/test-errors/uuid/{id}")
        public void requireUuid(@PathVariable("id") UUID id) {
        }

        @GetMapping("/test-errors/data-integrity")
        public void throwDataIntegrity() {
            throw new DataIntegrityViolationException("duplicate key violates unique constraint");
        }

        @GetMapping("/test-errors/lock-timeout")
        public void throwLockTimeout() {
            throw new PessimisticLockingFailureException("lock timeout exceeded");
        }
    }

    @Getter
    @Setter
    static class SampleRequest {

        @NotBlank(message = "title must not be blank")
        private String title;
    }
}
