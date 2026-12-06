package cl.deliciasdelsur.backend.repository;

import cl.deliciasdelsur.backend.model.Devolucion;
import cl.deliciasdelsur.backend.model.EstadoDevolucion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface DevolucionRepository extends JpaRepository<Devolucion, Long> {
    List<Devolucion> findAllByOrderByFechaDesc();
    List<Devolucion> findByUsuarioCorreoOrderByFechaDesc(String correo);
    List<Devolucion> findByBoletaId(Long boletaId);
    List<Devolucion> findByEstadoAndFechaResolucionBetween(EstadoDevolucion estado, LocalDateTime desde, LocalDateTime hasta);
}
