package com.example.documentos;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.profiles.active=prod",
        "spring.datasource.url=jdbc:h2:mem:gestor-swagger-prod;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.security.oauth2.client.registration.google.client-id=test-id",
        "spring.security.oauth2.client.registration.google.client-secret=test-secret"
})
class SwaggerProdDisabledTest {

    @Autowired private MockMvc mockMvc;

    @Test
    void swaggerAndApiDocsAreNotExposedInProdProfile() throws Exception {
        MvcResult anonymousDocs = mockMvc.perform(get("/v3/api-docs")).andReturn();
        assertFalse(anonymousDocs.getResponse().getContentAsString().contains("\"openapi\""));
        assertFalse(anonymousDocs.getResponse().getStatus() == 200);

        mockMvc.perform(get("/swagger-ui.html")).andExpect(result ->
                org.junit.jupiter.api.Assertions.assertNotEquals(200, result.getResponse().getStatus()));

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                "ana@example.com", "n/a", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("SPRING_SECURITY_CONTEXT", context);

        mockMvc.perform(get("/v3/api-docs").session(session)).andExpect(status().isNotFound());
        mockMvc.perform(get("/swagger-ui.html").session(session)).andExpect(status().isNotFound());
        mockMvc.perform(get("/swagger-ui/index.html").session(session)).andExpect(status().isNotFound());
    }
}
