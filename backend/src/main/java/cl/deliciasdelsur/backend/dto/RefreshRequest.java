package cl.deliciasdelsur.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

// Cuerpo de POST /auth/refresh: el token de renovación entregado en el login
@Data
public class RefreshRequest {

    @NotBlank(message = "El token de renovación es obligatorio")
    private String refreshToken;
}
