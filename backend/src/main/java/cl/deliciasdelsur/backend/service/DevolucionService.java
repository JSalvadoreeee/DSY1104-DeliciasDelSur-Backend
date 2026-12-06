package cl.deliciasdelsur.backend.service;

import cl.deliciasdelsur.backend.dto.DevolucionRequest;
import cl.deliciasdelsur.backend.dto.ItemBoletaRequest;
import cl.deliciasdelsur.backend.exception.RecursoNoEncontradoException;
import cl.deliciasdelsur.backend.exception.ReglaNegocioException;
import cl.deliciasdelsur.backend.model.Boleta;
import cl.deliciasdelsur.backend.model.DetalleBoleta;
import cl.deliciasdelsur.backend.model.DetalleDevolucion;
import cl.deliciasdelsur.backend.model.Devolucion;
import cl.deliciasdelsur.backend.model.EstadoDevolucion;
import cl.deliciasdelsur.backend.model.Producto;
import cl.deliciasdelsur.backend.model.Usuario;
import cl.deliciasdelsur.backend.repository.BoletaRepository;
import cl.deliciasdelsur.backend.repository.DevolucionRepository;
import cl.deliciasdelsur.backend.repository.ProductoRepository;
import cl.deliciasdelsur.backend.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Lógica de negocio de devoluciones: el cliente solicita, el administrador aprueba (repone stock) o rechaza
@Service
@RequiredArgsConstructor
public class DevolucionService {

    // Días desde la compra durante los cuales se puede pedir una devolución
    public static final int PLAZO_DIAS = 10;

    private final DevolucionRepository devolucionRepository;
    private final BoletaRepository boletaRepository;
    private final ProductoRepository productoRepository;
    private final UsuarioRepository usuarioRepository;

    @Transactional
    public Devolucion solicitar(String correo, DevolucionRequest request) {
        Usuario usuario = usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));

        // Una boleta ajena se trata como inexistente para no revelar que existe
        Boleta boleta = boletaRepository.findById(request.getBoletaId())
                .filter(b -> b.getUsuario().getId().equals(usuario.getId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("Boleta no encontrada con id " + request.getBoletaId()));

        if (boleta.getFecha().plusDays(PLAZO_DIAS).isBefore(LocalDateTime.now())) {
            throw new ReglaNegocioException("Ya pasó el plazo de " + PLAZO_DIAS + " días para solicitar la devolución de esta compra");
        }

        // Si el mismo producto viene repetido, se suman las cantidades
        Map<Long, Integer> pedidas = new LinkedHashMap<>();
        for (ItemBoletaRequest item : request.getItems()) {
            pedidas.merge(item.getProductoId(), item.getCantidad(), Integer::sum);
        }

        Map<Long, Integer> yaComprometidas = cantidadesComprometidas(boleta.getId());
        Devolucion devolucion = Devolucion.builder()
                .boleta(boleta)
                .usuario(usuario)
                .motivo(request.getMotivo().trim())
                .montoReembolso(0)
                .build();

        int monto = 0;
        for (Map.Entry<Long, Integer> pedida : pedidas.entrySet()) {
            DetalleBoleta linea = boleta.getDetalles().stream()
                    .filter(d -> d.getProducto().getId().equals(pedida.getKey()))
                    .findFirst()
                    .orElseThrow(() -> new ReglaNegocioException(
                            "El producto " + pedida.getKey() + " no pertenece a la boleta " + boleta.getId()));

            int disponibles = linea.getCantidad() - yaComprometidas.getOrDefault(linea.getId(), 0);
            if (pedida.getValue() > disponibles) {
                throw new ReglaNegocioException("Solo puedes devolver " + disponibles + " unidad(es) de \""
                        + linea.getProducto().getNombre() + "\"");
            }

            int subtotal = linea.getPrecioUnitario() * pedida.getValue();
            devolucion.getDetalles().add(DetalleDevolucion.builder()
                    .devolucion(devolucion)
                    .detalleBoleta(linea)
                    .cantidad(pedida.getValue())
                    .precioUnitario(linea.getPrecioUnitario())
                    .subtotal(subtotal)
                    .build());
            monto += subtotal;
        }

        devolucion.setMontoReembolso(monto);
        return devolucionRepository.save(devolucion);
    }

    // Aprobar repone el stock de cada producto y actualiza el estado de la boleta
    @Transactional
    public Devolucion aprobar(Long id) {
        Devolucion devolucion = obtener(id);
        exigirSolicitada(devolucion);

        for (DetalleDevolucion detalle : devolucion.getDetalles()) {
            Long productoId = detalle.getDetalleBoleta().getProducto().getId();
            Producto producto = productoRepository.buscarParaActualizar(productoId)
                    .orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado con id " + productoId));
            producto.setStock(producto.getStock() + detalle.getCantidad());
        }

        devolucion.setEstado(EstadoDevolucion.APROBADA);
        devolucion.setFechaResolucion(LocalDateTime.now());
        Devolucion guardada = devolucionRepository.save(devolucion);

        actualizarEstadoBoleta(guardada.getBoleta());
        return guardada;
    }

    @Transactional
    public Devolucion rechazar(Long id, String respuesta) {
        Devolucion devolucion = obtener(id);
        exigirSolicitada(devolucion);

        devolucion.setEstado(EstadoDevolucion.RECHAZADA);
        devolucion.setRespuesta(respuesta.trim());
        devolucion.setFechaResolucion(LocalDateTime.now());
        return devolucionRepository.save(devolucion);
    }

    // El cliente puede retirar su solicitud mientras nadie la haya resuelto; el administrador también
    @Transactional
    public void cancelar(Long id, String correo, boolean esAdministrador) {
        Devolucion devolucion = obtener(id);
        if (!esAdministrador && !devolucion.getUsuario().getCorreo().equals(correo)) {
            throw new RecursoNoEncontradoException("Devolución no encontrada con id " + id);
        }
        exigirSolicitada(devolucion);
        devolucionRepository.delete(devolucion);
    }

    @Transactional(readOnly = true)
    public List<Devolucion> listar() {
        return devolucionRepository.findAllByOrderByFechaDesc();
    }

    @Transactional(readOnly = true)
    public List<Devolucion> misDevoluciones(String correo) {
        return devolucionRepository.findByUsuarioCorreoOrderByFechaDesc(correo);
    }

    @Transactional(readOnly = true)
    public Devolucion obtener(Long id) {
        return devolucionRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Devolución no encontrada con id " + id));
    }

    private void exigirSolicitada(Devolucion devolucion) {
        if (devolucion.getEstado() != EstadoDevolucion.SOLICITADA) {
            throw new ReglaNegocioException("La devolución ya fue " + devolucion.getEstado().name().toLowerCase()
                    + " y no se puede modificar");
        }
    }

    // Unidades de cada línea de la boleta que ya están pedidas o aprobadas (las rechazadas no cuentan)
    private Map<Long, Integer> cantidadesComprometidas(Long boletaId) {
        Map<Long, Integer> comprometidas = new HashMap<>();
        for (Devolucion existente : devolucionRepository.findByBoletaId(boletaId)) {
            if (existente.getEstado() == EstadoDevolucion.RECHAZADA) {
                continue;
            }
            for (DetalleDevolucion detalle : existente.getDetalles()) {
                comprometidas.merge(detalle.getDetalleBoleta().getId(), detalle.getCantidad(), Integer::sum);
            }
        }
        return comprometidas;
    }

    // DEVUELTA si todas las unidades compradas fueron devueltas; si no, DEVOLUCION_PARCIAL
    private void actualizarEstadoBoleta(Boleta boleta) {
        Map<Long, Integer> aprobadas = new HashMap<>();
        for (Devolucion existente : devolucionRepository.findByBoletaId(boleta.getId())) {
            if (existente.getEstado() == EstadoDevolucion.APROBADA) {
                for (DetalleDevolucion detalle : existente.getDetalles()) {
                    aprobadas.merge(detalle.getDetalleBoleta().getId(), detalle.getCantidad(), Integer::sum);
                }
            }
        }
        boolean todoDevuelto = boleta.getDetalles().stream()
                .allMatch(linea -> aprobadas.getOrDefault(linea.getId(), 0) >= linea.getCantidad());
        boleta.setEstado(todoDevuelto ? "DEVUELTA" : "DEVOLUCION_PARCIAL");
        boletaRepository.save(boleta);
    }
}
