package com.example.documentos.web;

import com.example.documentos.dto.LoginRequest;
import com.example.documentos.dto.RegisterRequest;
import com.example.documentos.dto.ResendVerificationRequest;
import com.example.documentos.dto.UserDto;
import com.example.documentos.dto.VerifyEmailRequest;
import com.example.documentos.service.AuthRateLimiter;
import com.example.documentos.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService userService;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;
    private final AuthRateLimiter authRateLimiter;

    public AuthController(UserService userService,
                          AuthenticationManager authenticationManager,
                          SecurityContextRepository securityContextRepository,
                          CsrfTokenRepository csrfTokenRepository,
                          AuthRateLimiter authRateLimiter) {
        this.userService = userService;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
        this.authRateLimiter = authRateLimiter;
    }

    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken token = csrfTokenRepository.loadToken(request);
        if (token == null) {
            token = csrfTokenRepository.generateToken(request);
        }
        csrfTokenRepository.saveToken(token, request, response);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public UserDto me() {
        return userService.me();
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto register(@Valid @RequestBody RegisterRequest request, HttpServletRequest servletRequest) {
        authRateLimiter.checkAndRecordRegister(clientIp(servletRequest));
        return userService.register(request);
    }

    @PostMapping("/verify-email")
    public Map<String, String> verifyEmail(@Valid @RequestBody VerifyEmailRequest request,
                                           HttpServletRequest servletRequest) {
        authRateLimiter.checkAndRecordVerify(clientIp(servletRequest));
        userService.verifyEmail(request.token());
        return Map.of("message", "Correo electrónico verificado correctamente. Ya puedes iniciar sesión.");
    }

    @PostMapping("/resend-verification")
    public Map<String, String> resendVerification(@Valid @RequestBody ResendVerificationRequest request,
                                                  HttpServletRequest servletRequest) {
        authRateLimiter.checkAndRecordResend(clientIp(servletRequest), request.email());
        userService.resendVerification(request.email());
        return Map.of("message", "Si existe una cuenta pendiente de verificación, te hemos enviado un nuevo enlace.");
    }

    @PostMapping("/login")
    public UserDto login(@Valid @RequestBody LoginRequest request,
                         HttpServletRequest servletRequest,
                         HttpServletResponse servletResponse) {
        String ip = clientIp(servletRequest);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        authRateLimiter.checkLoginAllowed(ip, email);

        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, request.password()));
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            if (servletRequest.getSession(false) != null) {
                servletRequest.changeSessionId();
            }
            securityContextRepository.saveContext(context, servletRequest, servletResponse);
            authRateLimiter.onLoginSuccess(email);
            return userService.me();
        } catch (DisabledException e) {
            throw new DisabledException("Debes verificar tu correo electrónico antes de iniciar sesión");
        } catch (AuthenticationException e) {
            authRateLimiter.onLoginFailure(ip, email);
            throw e;
        }
    }

    private String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }
}
