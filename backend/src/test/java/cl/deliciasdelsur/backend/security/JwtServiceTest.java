package cl.deliciasdelsur.backend.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String SECRETO = "DeliciasDelSurClaveSecretaSuperSeguraParaFirmarTokensJWT2026DSY1104";

    private JwtService jwtService;
    private UserDetails usuario;

    @BeforeEach
    void preparar() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey", SECRETO);
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 60_000L);
        ReflectionTestUtils.setField(jwtService, "refreshExpiration", 120_000L);
        usuario = new User("admin@deliciasdelsur.cl", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR")));
    }

    @Test
    void elTokenDeAccesoTraeCorreoRolIdYTipo() {
        String token = jwtService.generateToken(usuario, "ADMINISTRADOR", 1L, "Administrador");

        assertEquals("admin@deliciasdelsur.cl", jwtService.extractUsername(token));
        assertEquals("ADMINISTRADOR", jwtService.extractClaim(token, c -> c.get("rol", String.class)));
        Integer userId = jwtService.extractClaim(token, c -> c.get("userId", Integer.class));
        assertEquals(1, userId.intValue());
        assertTrue(jwtService.isAccessToken(token));
        assertTrue(jwtService.isTokenValid(token, usuario));
    }

    @Test
    void elTokenDeRenovacionNoSirveComoTokenDeAcceso() {
        String refresh = jwtService.generateRefreshToken(usuario);

        assertFalse(jwtService.isAccessToken(refresh));
    }

    @Test
    void validarUnTokenDeRenovacionDevuelveElCorreoDelUsuario() {
        String refresh = jwtService.generateRefreshToken(usuario);

        assertEquals("admin@deliciasdelsur.cl", jwtService.validarRefreshToken(refresh));
    }

    @Test
    void unTokenDeAccesoNoSirveParaRenovar() {
        String acceso = jwtService.generateToken(usuario, "ADMINISTRADOR", 1L, "Administrador");

        assertThrows(JwtException.class, () -> jwtService.validarRefreshToken(acceso));
    }

    @Test
    void rechazaUnTokenDeRenovacionVencido() {
        ReflectionTestUtils.setField(jwtService, "refreshExpiration", -1_000L);
        String vencido = jwtService.generateRefreshToken(usuario);

        assertThrows(JwtException.class, () -> jwtService.validarRefreshToken(vencido));
    }

    @Test
    void rechazaUnTokenDeAccesoVencido() {
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", -1_000L);
        String vencido = jwtService.generateToken(usuario, "ADMINISTRADOR", 1L, "Administrador");

        assertThrows(JwtException.class, () -> jwtService.isTokenValid(vencido, usuario));
    }

    @Test
    void noValidaElTokenDeOtroUsuario() {
        String token = jwtService.generateToken(usuario, "ADMINISTRADOR", 1L, "Administrador");
        UserDetails otro = new User("otro@correo.cl", "x", List.of());

        assertFalse(jwtService.isTokenValid(token, otro));
    }

    @Test
    void rechazaUnTokenFirmadoConOtraClave() {
        String falso = Jwts.builder()
                .subject("admin@deliciasdelsur.cl")
                .claim("tipo", "refresh")
                .signWith(Keys.hmacShaKeyFor("OtraClaveDistintaDeAlMenosTreintaYDosBytesParaHS256!!".getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThrows(JwtException.class, () -> jwtService.validarRefreshToken(falso));
    }

    @Test
    void losTokensAnterioresSinTipoSeTratanComoDeAcceso() {
        String antiguo = Jwts.builder()
                .subject("admin@deliciasdelsur.cl")
                .signWith(Keys.hmacShaKeyFor(SECRETO.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertTrue(jwtService.isAccessToken(antiguo));
    }
}
