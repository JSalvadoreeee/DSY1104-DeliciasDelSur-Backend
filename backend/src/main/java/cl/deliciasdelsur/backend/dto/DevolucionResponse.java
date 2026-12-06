package cl.deliciasdelsur.backend.dto;

import cl.deliciasdelsur.backend.model.DetalleDevolucion;
import cl.deliciasdelsur.backend.model.Devolucion;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class DevolucionResponse {
    private Long id;
    private LocalDateTime fecha;
    private String estado;
    private String motivo;
    private String respuesta;
    private Integer montoReembolso;
    private LocalDateTime fechaResolucion;
    private Long boletaId;
    private Long clienteId;
    private String clienteNombre;
    private String clienteCorreo;
    private List<Detalle> detalles;

    @Data
    @Builder
    public static class Detalle {
        private Long id;
        private Long productoId;
        private String productoNombre;
        private Integer cantidad;
        private Integer precioUnitario;
        private Integer subtotal;

        public static Detalle de(DetalleDevolucion d) {
            return Detalle.builder()
                    .id(d.getId())
                    .productoId(d.getDetalleBoleta().getProducto().getId())
                    .productoNombre(d.getDetalleBoleta().getProducto().getNombre())
                    .cantidad(d.getCantidad())
                    .precioUnitario(d.getPrecioUnitario())
                    .subtotal(d.getSubtotal())
                    .build();
        }
    }

    public static DevolucionResponse de(Devolucion d) {
        return DevolucionResponse.builder()
                .id(d.getId())
                .fecha(d.getFecha())
                .estado(d.getEstado().name())
                .motivo(d.getMotivo())
                .respuesta(d.getRespuesta())
                .montoReembolso(d.getMontoReembolso())
                .fechaResolucion(d.getFechaResolucion())
                .boletaId(d.getBoleta().getId())
                .clienteId(d.getUsuario().getId())
                .clienteNombre(d.getUsuario().getNombre())
                .clienteCorreo(d.getUsuario().getCorreo())
                .detalles(d.getDetalles().stream().map(Detalle::de).toList())
                .build();
    }
}
