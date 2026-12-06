package cl.deliciasdelsur.backend.controller;

import cl.deliciasdelsur.backend.dto.AuthResponse;
import cl.deliciasdelsur.backend.dto.LoginRequest;
import cl.deliciasdelsur.backend.dto.RefreshRequest;
import cl.deliciasdelsur.backend.dto.RegistroRequest;
import cl.deliciasdelsur.backend.model.Rol;
import cl.deliciasdelsur.backend.model.Usuario;
import cl.deliciasdelsur.backend.repository.UsuarioRepository;
import cl.deliciasdelsur.backend.security.JwtService;
import io.jsonwebtoken.JwtException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Autenticación", description = "Endpoints públicos para inicio de sesión, registro de clientes y renovación del token")
public class AuthController {

    private static final String MENSAJE_SESION_VENCIDA = "La sesión venció, inicia sesión nuevamente";

    private final AuthenticationManager authenticationManager;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @PostMapping("/login")
    @Operation(summary = "Iniciar sesión y obtener el token de acceso y el de renovación")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getCorreo(), request.getPassword())
            );
        } catch (DisabledException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("mensaje", "La cuenta se encuentra desactivada"));
        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("mensaje", "Correo o contraseña incorrectos"));
        }

        Usuario usuario = usuarioRepository.findByCorreo(request.getCorreo())
                .orElseThrow();

        if (!usuario.getEstado()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("mensaje", "La cuenta se encuentra desactivada"));
        }

        return ResponseEntity.ok(construirRespuesta(usuario));
    }

    @PostMapping("/registro")
    @Operation(summary = "Registrar nuevo usuario con rol CLIENTE")
    public ResponseEntity<?> registro(@Valid @RequestBody RegistroRequest request) {
        if (usuarioRepository.existsByCorreo(request.getCorreo())) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("mensaje", "El correo ya se encuentra registrado"));
        }

        Usuario nuevoUsuario = Usuario.builder()
                .nombre(request.getNombre())
                .correo(request.getCorreo())
                .password(passwordEncoder.encode(request.getPassword()))
                .rol(Rol.CLIENTE)
                .direccion(request.getDireccion())
                .telefono(request.getTelefono())
                .estado(true)
                .build();

        Usuario guardado = usuarioRepository.save(nuevoUsuario);
        return ResponseEntity.status(HttpStatus.CREATED).body(construirRespuesta(guardado));
    }

    // Renovación: se canjea el token de renovación (7 días) por un nuevo token de acceso (30 min) y uno de renovación nuevo
    @PostMapping("/refresh")
    @Operation(summary = "Renovar la sesión con el token de renovación")
    public ResponseEntity<?> refresh(@Valid @RequestBody RefreshRequest request) {
        String correo;
        try {
            correo = jwtService.validarRefreshToken(request.getRefreshToken());
        } catch (JwtException | IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("mensaje", MENSAJE_SESION_VENCIDA));
        }

        // Se vuelve a leer el usuario: si lo desactivaron o lo borraron, ya no puede renovar
        return usuarioRepository.findByCorreo(correo)
                .filter(Usuario::getEstado)
                .<ResponseEntity<?>>map(usuario -> ResponseEntity.ok(construirRespuesta(usuario)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("mensaje", MENSAJE_SESION_VENCIDA)));
    }

    private AuthResponse construirRespuesta(Usuario usuario) {
        User userDetails = new User(
                usuario.getCorreo(),
                usuario.getPassword(),
                List.of(new SimpleGrantedAuthority("ROLE_" + usuario.getRol().name()))
        );

        return AuthResponse.builder()
                .token(jwtService.generateToken(userDetails, usuario.getRol().name(), usuario.getId(), usuario.getNombre()))
                .refreshToken(jwtService.generateRefreshToken(userDetails))
                .id(usuario.getId())
                .nombre(usuario.getNombre())
                .correo(usuario.getCorreo())
                .rol(usuario.getRol().name())
                .build();
    }
}
