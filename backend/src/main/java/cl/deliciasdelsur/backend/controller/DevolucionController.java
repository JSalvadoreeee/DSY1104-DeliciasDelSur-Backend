package cl.deliciasdelsur.backend.controller;

import cl.deliciasdelsur.backend.dto.DevolucionRequest;
import cl.deliciasdelsur.backend.dto.DevolucionResponse;
import cl.deliciasdelsur.backend.dto.RechazoDevolucionRequest;
import cl.deliciasdelsur.backend.service.DevolucionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/devoluciones")
@RequiredArgsConstructor
@Tag(name = "Devoluciones", description = "El cliente solicita la devolución; el administrador la aprueba o la rechaza")
public class DevolucionController {

    private final DevolucionService devolucionService;

    @PostMapping
    @Operation(summary = "Solicitar la devolución de productos de una compra propia (CLIENTE o ADMINISTRADOR)")
    public ResponseEntity<DevolucionResponse> solicitar(@Valid @RequestBody DevolucionRequest request,
                                                        Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(DevolucionResponse.de(devolucionService.solicitar(authentication.getName(), request)));
    }

    @GetMapping("/mis-devoluciones")
    @Operation(summary = "Devoluciones del usuario autenticado")
    public List<DevolucionResponse> misDevoluciones(Authentication authentication) {
        return devolucionService.misDevoluciones(authentication.getName()).stream().map(DevolucionResponse::de).toList();
    }

    @GetMapping
    @Operation(summary = "Listar todas las devoluciones (ADMINISTRADOR)")
    public List<DevolucionResponse> listar() {
        return devolucionService.listar().stream().map(DevolucionResponse::de).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalle de una devolución (ADMINISTRADOR)")
    public DevolucionResponse obtener(@PathVariable Long id) {
        return DevolucionResponse.de(devolucionService.obtener(id));
    }

    @PutMapping("/{id}/aprobar")
    @Operation(summary = "Aprobar una devolución y reponer el stock (ADMINISTRADOR)")
    public DevolucionResponse aprobar(@PathVariable Long id) {
        return DevolucionResponse.de(devolucionService.aprobar(id));
    }

    @PutMapping("/{id}/rechazar")
    @Operation(summary = "Rechazar una devolución indicando el motivo (ADMINISTRADOR)")
    public DevolucionResponse rechazar(@PathVariable Long id, @Valid @RequestBody RechazoDevolucionRequest request) {
        return DevolucionResponse.de(devolucionService.rechazar(id, request.getRespuesta()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Retirar una solicitud que aún no fue resuelta (el dueño o el ADMINISTRADOR)")
    public ResponseEntity<Void> cancelar(@PathVariable Long id, Authentication authentication) {
        boolean esAdministrador = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMINISTRADOR"));
        devolucionService.cancelar(id, authentication.getName(), esAdministrador);
        return ResponseEntity.noContent().build();
    }
}
