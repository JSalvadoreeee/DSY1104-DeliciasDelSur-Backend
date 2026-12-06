package cl.deliciasdelsur.backend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

// Solicitud del cliente: de qué boleta, qué productos y cuántas unidades, y por qué
@Data
public class DevolucionRequest {

    @NotNull(message = "La boleta es obligatoria")
    private Long boletaId;

    @NotBlank(message = "El motivo es obligatorio")
    @Size(min = 5, max = 500, message = "El motivo debe tener entre 5 y 500 caracteres")
    private String motivo;

    @NotEmpty(message = "Debes indicar al menos un producto a devolver")
    @Valid
    private List<ItemBoletaRequest> items;
}
