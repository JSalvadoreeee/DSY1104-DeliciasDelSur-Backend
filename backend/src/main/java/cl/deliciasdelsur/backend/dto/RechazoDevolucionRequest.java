package cl.deliciasdelsur.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

// Motivo con el que el administrador rechaza la devolución
@Data
public class RechazoDevolucionRequest {

    @NotBlank(message = "Debes indicar el motivo del rechazo")
    @Size(max = 500, message = "El motivo del rechazo no puede superar los 500 caracteres")
    private String respuesta;
}
