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
import cl.deliciasdelsur.backend.model.Rol;
import cl.deliciasdelsur.backend.model.Usuario;
import cl.deliciasdelsur.backend.repository.BoletaRepository;
import cl.deliciasdelsur.backend.repository.DevolucionRepository;
import cl.deliciasdelsur.backend.repository.ProductoRepository;
import cl.deliciasdelsur.backend.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DevolucionServiceTest {

    private static final String CORREO = "cliente@deliciasdelsur.cl";

    @Mock
    private DevolucionRepository devolucionRepository;
    @Mock
    private BoletaRepository boletaRepository;
    @Mock
    private ProductoRepository productoRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @InjectMocks
    private DevolucionService devolucionService;

    private Usuario cliente;
    private Producto mermelada;
    private Producto salsa;
    private Boleta boleta;
    private DetalleBoleta lineaMermelada; // 3 unidades a 2000
    private DetalleBoleta lineaSalsa;     // 1 unidad a 1800

    @BeforeEach
    void preparar() {
        cliente = Usuario.builder().id(3L).nombre("Cliente").correo(CORREO).rol(Rol.CLIENTE).build();
        mermelada = Producto.builder().id(1L).nombre("Mermelada").stock(5).build();
        salsa = Producto.builder().id(2L).nombre("Salsa").stock(0).build();

        boleta = Boleta.builder().id(10L).usuario(cliente).total(7800).fecha(LocalDateTime.now().minusDays(2)).build();
        lineaMermelada = DetalleBoleta.builder().id(100L).boleta(boleta).producto(mermelada)
                .cantidad(3).precioUnitario(2000).subtotal(6000).build();
        lineaSalsa = DetalleBoleta.builder().id(101L).boleta(boleta).producto(salsa)
                .cantidad(1).precioUnitario(1800).subtotal(1800).build();
        boleta.getDetalles().add(lineaMermelada);
        boleta.getDetalles().add(lineaSalsa);
    }

    private ItemBoletaRequest item(Long productoId, int cantidad) {
        ItemBoletaRequest item = new ItemBoletaRequest();
        item.setProductoId(productoId);
        item.setCantidad(cantidad);
        return item;
    }

    private DevolucionRequest solicitud(ItemBoletaRequest... items) {
        DevolucionRequest request = new DevolucionRequest();
        request.setBoletaId(10L);
        request.setMotivo("Llegó en mal estado");
        request.setItems(List.of(items));
        return request;
    }

    private void usuarioYBoletaExisten() {
        when(usuarioRepository.findByCorreo(CORREO)).thenReturn(Optional.of(cliente));
        when(boletaRepository.findById(10L)).thenReturn(Optional.of(boleta));
    }

    private Devolucion devolucionConLinea(EstadoDevolucion estado, DetalleBoleta linea, int cantidad) {
        Devolucion devolucion = Devolucion.builder().id(5L).estado(estado).boleta(boleta).usuario(cliente)
                .motivo("motivo").montoReembolso(0).build();
        devolucion.getDetalles().add(DetalleDevolucion.builder().devolucion(devolucion).detalleBoleta(linea)
                .cantidad(cantidad).precioUnitario(linea.getPrecioUnitario()).subtotal(0).build());
        return devolucion;
    }

    // ---------- solicitar ----------

    @Test
    void solicitarCalculaElReembolsoConElPrecioQuePagoElCliente() {
        usuarioYBoletaExisten();
        when(devolucionRepository.findByBoletaId(10L)).thenReturn(List.of());
        when(devolucionRepository.save(any(Devolucion.class))).thenAnswer(inv -> inv.getArgument(0));

        Devolucion devolucion = devolucionService.solicitar(CORREO, solicitud(item(1L, 2)));

        assertEquals(EstadoDevolucion.SOLICITADA, devolucion.getEstado());
        assertEquals(4000, devolucion.getMontoReembolso());
        assertEquals(1, devolucion.getDetalles().size());
        assertEquals(2, devolucion.getDetalles().get(0).getCantidad());
    }

    @Test
    void solicitarSumaLasCantidadesDeUnProductoRepetido() {
        usuarioYBoletaExisten();
        when(devolucionRepository.findByBoletaId(10L)).thenReturn(List.of());
        when(devolucionRepository.save(any(Devolucion.class))).thenAnswer(inv -> inv.getArgument(0));

        Devolucion devolucion = devolucionService.solicitar(CORREO,
                solicitud(item(1L, 1), item(1L, 2)));

        assertEquals(1, devolucion.getDetalles().size());
        assertEquals(3, devolucion.getDetalles().get(0).getCantidad());
        assertEquals(6000, devolucion.getMontoReembolso());
    }

    @Test
    void solicitarNoPermiteDevolverMasUnidadesDeLasQueQuedan() {
        usuarioYBoletaExisten();
        when(devolucionRepository.findByBoletaId(10L))
                .thenReturn(List.of(devolucionConLinea(EstadoDevolucion.APROBADA, lineaMermelada, 2)));

        ReglaNegocioException error = assertThrows(ReglaNegocioException.class,
                () -> devolucionService.solicitar(CORREO, solicitud(item(1L, 2))));

        assertTrue(error.getMessage().contains("Solo puedes devolver 1"));
        verify(devolucionRepository, never()).save(any());
    }

    @Test
    void solicitarIgnoraLasDevolucionesRechazadasAlContarLasUnidades() {
        usuarioYBoletaExisten();
        when(devolucionRepository.findByBoletaId(10L))
                .thenReturn(List.of(devolucionConLinea(EstadoDevolucion.RECHAZADA, lineaMermelada, 3)));
        when(devolucionRepository.save(any(Devolucion.class))).thenAnswer(inv -> inv.getArgument(0));

        Devolucion devolucion = devolucionService.solicitar(CORREO, solicitud(item(1L, 3)));

        assertEquals(6000, devolucion.getMontoReembolso());
    }

    @Test
    void solicitarRechazaUnProductoQueNoEstabaEnLaBoleta() {
        usuarioYBoletaExisten();
        when(devolucionRepository.findByBoletaId(10L)).thenReturn(List.of());

        assertThrows(ReglaNegocioException.class,
                () -> devolucionService.solicitar(CORREO, solicitud(item(77L, 1))));
    }

    @Test
    void solicitarTrataUnaBoletaAjenaComoSiNoExistiera() {
        boleta.setUsuario(Usuario.builder().id(99L).correo("otro@correo.cl").rol(Rol.CLIENTE).build());
        usuarioYBoletaExisten();

        assertThrows(RecursoNoEncontradoException.class,
                () -> devolucionService.solicitar(CORREO, solicitud(item(1L, 1))));
    }

    @Test
    void solicitarRechazaUnaCompraFueraDelPlazo() {
        boleta.setFecha(LocalDateTime.now().minusDays(DevolucionService.PLAZO_DIAS + 1L));
        usuarioYBoletaExisten();

        ReglaNegocioException error = assertThrows(ReglaNegocioException.class,
                () -> devolucionService.solicitar(CORREO, solicitud(item(1L, 1))));

        assertTrue(error.getMessage().contains("plazo"));
    }

    // ---------- aprobar ----------

    @Test
    void aprobarReponeElStockYMarcaLaBoletaComoDevolucionParcial() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.SOLICITADA, lineaMermelada, 2);
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));
        when(productoRepository.buscarParaActualizar(1L)).thenReturn(Optional.of(mermelada));
        when(devolucionRepository.save(any(Devolucion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(devolucionRepository.findByBoletaId(10L)).thenReturn(List.of(devolucion));
        when(boletaRepository.save(any(Boleta.class))).thenAnswer(inv -> inv.getArgument(0));

        Devolucion aprobada = devolucionService.aprobar(5L);

        assertEquals(EstadoDevolucion.APROBADA, aprobada.getEstado());
        assertNotNull(aprobada.getFechaResolucion());
        assertEquals(7, mermelada.getStock());
        assertEquals("DEVOLUCION_PARCIAL", boleta.getEstado());
    }

    @Test
    void aprobarMarcaLaBoletaComoDevueltaCuandoSeDevuelveTodo() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.SOLICITADA, lineaMermelada, 3);
        devolucion.getDetalles().add(DetalleDevolucion.builder().devolucion(devolucion).detalleBoleta(lineaSalsa)
                .cantidad(1).precioUnitario(1800).subtotal(1800).build());
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));
        when(productoRepository.buscarParaActualizar(1L)).thenReturn(Optional.of(mermelada));
        when(productoRepository.buscarParaActualizar(2L)).thenReturn(Optional.of(salsa));
        when(devolucionRepository.save(any(Devolucion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(devolucionRepository.findByBoletaId(10L)).thenReturn(List.of(devolucion));
        when(boletaRepository.save(any(Boleta.class))).thenAnswer(inv -> inv.getArgument(0));

        devolucionService.aprobar(5L);

        assertEquals("DEVUELTA", boleta.getEstado());
        assertEquals(8, mermelada.getStock());
        assertEquals(1, salsa.getStock());
    }

    @Test
    void aprobarUnaDevolucionYaResueltaFalla() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.APROBADA, lineaMermelada, 1);
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));

        assertThrows(ReglaNegocioException.class, () -> devolucionService.aprobar(5L));

        verify(productoRepository, never()).buscarParaActualizar(any());
        assertEquals(5, mermelada.getStock());
    }

    @Test
    void aprobarUnaDevolucionInexistenteDa404() {
        when(devolucionRepository.findById(9L)).thenReturn(Optional.empty());

        assertThrows(RecursoNoEncontradoException.class, () -> devolucionService.aprobar(9L));
    }

    // ---------- rechazar ----------

    @Test
    void rechazarGuardaElMotivoYNoTocaElStock() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.SOLICITADA, lineaMermelada, 1);
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));
        when(devolucionRepository.save(any(Devolucion.class))).thenAnswer(inv -> inv.getArgument(0));

        Devolucion rechazada = devolucionService.rechazar(5L, "  El producto fue usado  ");

        assertEquals(EstadoDevolucion.RECHAZADA, rechazada.getEstado());
        assertEquals("El producto fue usado", rechazada.getRespuesta());
        assertEquals(5, mermelada.getStock());
    }

    // ---------- cancelar ----------

    @Test
    void cancelarEliminaLaSolicitudPropiaPendiente() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.SOLICITADA, lineaMermelada, 1);
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));

        devolucionService.cancelar(5L, CORREO, false);

        verify(devolucionRepository).delete(devolucion);
    }

    @Test
    void cancelarUnaSolicitudAjenaDa404() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.SOLICITADA, lineaMermelada, 1);
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));

        assertThrows(RecursoNoEncontradoException.class,
                () -> devolucionService.cancelar(5L, "otro@correo.cl", false));

        verify(devolucionRepository, never()).delete(any());
    }

    @Test
    void elAdministradorPuedeCancelarUnaSolicitudAjena() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.SOLICITADA, lineaMermelada, 1);
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));

        devolucionService.cancelar(5L, "admin@deliciasdelsur.cl", true);

        verify(devolucionRepository).delete(devolucion);
    }

    @Test
    void noSePuedeCancelarUnaSolicitudYaResuelta() {
        Devolucion devolucion = devolucionConLinea(EstadoDevolucion.RECHAZADA, lineaMermelada, 1);
        when(devolucionRepository.findById(5L)).thenReturn(Optional.of(devolucion));

        assertThrows(ReglaNegocioException.class, () -> devolucionService.cancelar(5L, CORREO, false));

        verify(devolucionRepository, never()).delete(any());
    }
}
