package com.example.documentos;

import com.example.documentos.domain.AppUser;
import com.example.documentos.repository.AppUserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:gestor-auth;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "management.health.mail.enabled=false",
        "spring.security.oauth2.client.registration.google.client-id=test-id",
        "spring.security.oauth2.client.registration.google.client-secret=test-secret"
})
class AuthFlowTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AppUserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @MockBean private JavaMailSender mailSender;

    private final AtomicInteger ipCounter = new AtomicInteger(10);

    @Test
    void requiresCsrfVerifiesEmailRotatesSessionAndAuthenticatesRequests() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String email = "ana-" + UUID.randomUUID() + "@example.com";
        String body = """
                {"name":"Ana","lastName":"López","age":29,
                 "email":"%s","password":"claveSegura123",
                 "confirmPassword":"claveSegura123"}
                """.formatted(email);

        mockMvc.perform(post("/api/auth/register")
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        String csrf = csrfToken(session);

        mockMvc.perform(post("/api/auth/register")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.lastName").value("López"))
                .andExpect(jsonPath("$.age").value(29));

        assertFalse(userRepository.findByEmailIgnoreCase(email).orElseThrow().isEmailVerified());

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        String text = captor.getValue().getText();
        int idx = text.indexOf("token=");
        assertTrue(idx > 0, "El correo debe incluir enlace con token");
        String rawToken = text.substring(idx + 6).split("\\R")[0].trim();
        assertTrue(rawToken.length() >= 40);

        mockMvc.perform(post("/api/auth/login")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"claveSegura123"}
                                """.formatted(email)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("verificar")));

        mockMvc.perform(post("/api/auth/verify-email")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/login")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"incorrecta"}
                                """.formatted(email)))
                .andExpect(status().isUnauthorized());

        String sessionIdBefore = session.getId();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"claveSegura123"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andReturn();

        MockHttpSession authenticatedSession = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(authenticatedSession);
        assertEquals(session.getId(), authenticatedSession.getId());
        assertNotEquals(sessionIdBefore, authenticatedSession.getId());

        mockMvc.perform(get("/api/auth/me").session(authenticatedSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        mockMvc.perform(get("/api/documents").session(authenticatedSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/endpoint-inexistente").session(authenticatedSession))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/logout").session(authenticatedSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/auth/logout")
                        .session(authenticatedSession).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/me").session(authenticatedSession))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void enforcesLoginRateLimitPerEmailAcrossDifferentIpsWithRetryAfterHeader() throws Exception {
        String email = "rate-email-" + UUID.randomUUID() + "@example.com";
        userRepository.save(AppUser.builder()
                .email(email)
                .name("Rate")
                .passwordHash(passwordEncoder.encode("PasswordBuena123"))
                .emailVerified(true)
                .build());

        MockHttpSession session = new MockHttpSession();
        String csrf = csrfToken(session);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                            .with(fromIp("10.40.1." + (i + 1)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"mala\"}"))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/auth/login")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp("10.40.99.99"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"mala\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        mockMvc.perform(post("/api/auth/login")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp("10.40.1.1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"otra-" + UUID.randomUUID() + "@example.com\",\"password\":\"mala\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void limitsResendPerEmailAndRegisterPerIpWithoutEnumeratingEmails() throws Exception {
        String unknownEmail = "desconocido-" + UUID.randomUUID() + "@example.com";
        MockHttpSession session = new MockHttpSession();
        String csrf = csrfToken(session);

        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/auth/resend-verification")
                            .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                            .with(fromIp(uniqueIp()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + unknownEmail + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").isString());
        }

        mockMvc.perform(post("/api/auth/resend-verification")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp(uniqueIp()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + unknownEmail + "\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        verify(mailSender, never()).send(argThat((SimpleMailMessage m) ->
                m.getTo() != null && java.util.Arrays.asList(m.getTo()).contains(unknownEmail)));

        String registerIp = uniqueIp();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/register")
                            .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                            .with(fromIp(registerIp))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"Reg","lastName":"Test","age":25,
                                     "email":"%s","password":"claveSegura123",
                                     "confirmPassword":"claveSegura123"}
                                    """.formatted("reg-" + i + "-" + UUID.randomUUID() + "@example.com")))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/auth/register")
                        .session(session).cookie(new Cookie("XSRF-TOKEN", csrf)).header("X-XSRF-TOKEN", csrf)
                        .with(fromIp(registerIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Reg","lastName":"Test","age":25,
                                 "email":"extra@example.com","password":"claveSegura123",
                                 "confirmPassword":"claveSegura123"}
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    private String csrfToken(MockHttpSession session) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isNoContent())
                .andReturn();
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie);
        return cookie.getValue();
    }

    private String uniqueIp() {
        return "198.51." + (ipCounter.incrementAndGet() % 250) + "." + (ipCounter.get() % 250 + 1);
    }

    private RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
