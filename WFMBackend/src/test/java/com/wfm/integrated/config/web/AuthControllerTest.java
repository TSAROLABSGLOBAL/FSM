package com.wfm.integrated.config.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wfm.integrated.common.web.GlobalExceptionHandler;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import com.wfm.integrated.config.service.AuthService;
import com.wfm.integrated.config.web.dto.TokenResponse;
import com.wfm.integrated.config.web.dto.UserResponse;
import com.wfm.integrated.config.web.dto.VerifyResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import({GlobalExceptionHandler.class, WebMvcTestSupport.class})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuthService authService;

    @Test
    void login_blankUsername_returns400ProblemDetail() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"secret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors[0]").value("username: must not be blank"));
    }

    @Test
    void login_validCredentials_returnsToken() throws Exception {
        UserResponse user = new UserResponse("admin-user-id", "admin", "admin@company.com", "Admin", "User", List.of("admin"));
        when(authService.login("admin", "Admin@2026!"))
                .thenReturn(new TokenResponse("jwt-token", "bearer", 3600, user));

        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"Admin@2026!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").value("jwt-token"))
                .andExpect(jsonPath("$.user.username").value("admin"));
    }

    @Test
    void verify_bearerToken_delegatesToService() throws Exception {
        UserResponse user = new UserResponse("u1", "admin", "admin@wfm.com", "Admin", "User", List.of("admin"));
        when(authService.verify("signed-jwt")).thenReturn(new VerifyResponse(true, user));

        mockMvc.perform(post("/auth/verify").header(HttpHeaders.AUTHORIZATION, "Bearer signed-jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.user.username").value("admin"));
    }

    @Test
    void verify_msalCookie_delegatesToService() throws Exception {
        when(authService.verify("cookie-token")).thenReturn(new VerifyResponse(false, null));

        mockMvc.perform(post("/auth/verify").cookie(new jakarta.servlet.http.Cookie("msal_id_token", "cookie-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false));
    }

    @Test
    void verify_noToken_returnsInvalid() throws Exception {
        when(authService.verify(null)).thenReturn(new VerifyResponse(false, null));

        mockMvc.perform(post("/auth/verify"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false));
    }
}
