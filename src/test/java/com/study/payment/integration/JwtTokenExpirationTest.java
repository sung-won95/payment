package com.study.payment.integration;

import com.study.payment.domain.Role;
import com.study.payment.domain.User;
import com.study.payment.repository.UserRepository;
import com.study.payment.security.JwtTokenProvider;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Transactional
class JwtTokenExpirationTest {

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
            .webAppContextSetup(webApplicationContext)
            .apply(springSecurity())
            .build();

        userRepository.deleteAll();
    }

    @Test
    @DisplayName("Integration: Expired JWT token should be rejected with 401 Unauthorized")
    void testExpiredJwtTokenIsRejected() throws Exception {
        // Given: Create a user
        User user = User.create("expirationTestUser", passwordEncoder.encode("password123"), Role.USER);
        userRepository.save(user);

        // Create an already expired token (expired 1 hour ago)
        SecretKey secretKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Date now = new Date();
        Date expiredDate = new Date(now.getTime() - 3600000); // 1 hour ago

        String expiredToken = Jwts.builder()
            .subject(user.getUsername())
            .claim("roles", "ROLE_USER")
            .issuedAt(new Date(now.getTime() - 7200000)) // Issued 2 hours ago
            .expiration(expiredDate)
            .signWith(secretKey)
            .compact();

        // When/Then: Attempt to access protected endpoint with expired token
        mockMvc.perform(get("/api/v1/payments")
                .header("Authorization", "Bearer " + expiredToken))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Integration: Valid JWT token should allow access to protected endpoints")
    void testValidJwtTokenAllowsAccess() throws Exception {
        // Given: Create a user and generate a valid token
        User user = User.create("validTokenUser", passwordEncoder.encode("password123"), Role.USER);
        User savedUser = userRepository.save(user);

        String validToken = jwtTokenProvider.generateToken(savedUser);

        // When/Then: Access protected endpoint with valid token
        mockMvc.perform(get("/api/v1/payments")
                .header("Authorization", "Bearer " + validToken))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Integration: Malformed JWT token should be rejected")
    void testMalformedJwtTokenIsRejected() throws Exception {
        // Given: A malformed token
        String malformedToken = "not.a.valid.jwt.token";

        // When/Then: Attempt to access protected endpoint with malformed token
        mockMvc.perform(get("/api/v1/payments")
                .header("Authorization", "Bearer " + malformedToken))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Integration: JWT token with invalid signature should be rejected")
    void testJwtTokenWithInvalidSignatureIsRejected() throws Exception {
        // Given: Create a token with a different secret
        SecretKey differentKey = Keys.hmacShaKeyFor(
            "differentSecretKeyForTestingMustBeAtLeast256BitsLongToWork".getBytes(StandardCharsets.UTF_8)
        );
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + 86400000);

        String tokenWithWrongSignature = Jwts.builder()
            .subject("testUser")
            .claim("roles", "ROLE_USER")
            .issuedAt(now)
            .expiration(expiryDate)
            .signWith(differentKey)
            .compact();

        // When/Then: Attempt to access protected endpoint with wrong signature token
        mockMvc.perform(get("/api/v1/payments")
                .header("Authorization", "Bearer " + tokenWithWrongSignature))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("JwtTokenProvider.validateToken returns false for expired token")
    void testJwtTokenProviderValidatesExpiredToken() {
        // Given: Create an expired token
        SecretKey secretKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Date now = new Date();
        Date expiredDate = new Date(now.getTime() - 3600000);

        String expiredToken = Jwts.builder()
            .subject("testUser")
            .claim("roles", "ROLE_USER")
            .issuedAt(new Date(now.getTime() - 7200000))
            .expiration(expiredDate)
            .signWith(secretKey)
            .compact();

        // When/Then: validateToken should return false
        assertThat(jwtTokenProvider.validateToken(expiredToken)).isFalse();
    }
}
