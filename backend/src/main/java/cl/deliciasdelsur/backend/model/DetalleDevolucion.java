package cl.deliciasdelsur.backend.model;

import jakarta.persistence.*;
import lombok.*;

// Línea de una devolución: cuántas unidades de una línea de la boleta se devuelven
@Entity
@Table(name = "detalle_devolucion")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DetalleDevolucion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer cantidad;

    // Precio que pagó el cliente por unidad (con la oferta de ese momento)
    @Column(nullable = false)
    private Integer precioUnitario;

    @Column(nullable = false)
    private Integer subtotal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "devolucion_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Devolucion devolucion;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "detalle_boleta_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private DetalleBoleta detalleBoleta;
}
