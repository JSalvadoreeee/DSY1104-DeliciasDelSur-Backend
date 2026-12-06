package cl.deliciasdelsur.backend.service;

import cl.deliciasdelsur.backend.dto.ReporteVentasResponse;
import cl.deliciasdelsur.backend.exception.ReglaNegocioException;
import cl.deliciasdelsur.backend.model.Boleta;
import cl.deliciasdelsur.backend.model.DetalleBoleta;
import cl.deliciasdelsur.backend.model.Devolucion;
import cl.deliciasdelsur.backend.model.EstadoDevolucion;
import cl.deliciasdelsur.backend.model.Producto;
import cl.deliciasdelsur.backend.repository.BoletaRepository;
import cl.deliciasdelsur.backend.repository.DevolucionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReporteServiceTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 11, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 11, 30);

    @Mock
    private BoletaRepository boletaRepository;
    @Mock
    private DevolucionRepository devolucionRepository;
    @InjectMocks
    private ReporteService reporteService;

    private Producto mermelada;
    private Producto salsa;

    @BeforeEach
    void preparar() {
        mermelada = Producto.builder().id(1L).nombre("Mermelada").build();
        salsa = Producto.builder().id(2L).nombre("Salsa").build();
    }

    // lineas: producto, cantidad, precio (repetido por cada línea de la boleta)
    private Boleta boleta(LocalDateTime fecha, Object... lineas) {
        Boleta boleta = Boleta.builder().fecha(fecha).total(0).build();
        int total = 0;
        for (int i = 0; i < lineas.length; i += 3) {
            Producto producto = (Producto) lineas[i];
            int cantidad = (Integer) lineas[i + 1];
            int precio = (Integer) lineas[i + 2];
            boleta.getDetalles().add(DetalleBoleta.builder().boleta(boleta).producto(producto)
                    .cantidad(cantidad).precioUnitario(precio).subtotal(cantidad * precio).build());
            total += cantidad * precio;
        }
        boleta.setTotal(total);
        return boleta;
    }

    private void devuelven(List<Boleta> boletas, List<Devolucion> devoluciones) {
        when(boletaRepository.findByFechaBetweenOrderByFechaDesc(any(), any())).thenReturn(boletas);
        when(devolucionRepository.findByEstadoAndFechaResolucionBetween(eq(EstadoDevolucion.APROBADA), any(), any()))
                .thenReturn(devoluciones);
    }

    @Test
    void calculaLosTotalesYDescuentaLasDevolucionesAprobadas() {
        devuelven(List.of(
                boleta(LocalDateTime.of(2026, 11, 12, 9, 0), mermelada, 2, 2000),
                boleta(LocalDateTime.of(2026, 11, 10, 15, 0), salsa, 1, 1800),
                boleta(LocalDateTime.of(2026, 11, 10, 10, 0), mermelada, 3, 2000)),
                List.of(Devolucion.builder().montoReembolso(2000).build()));

        ReporteVentasResponse reporte = reporteService.ventas(DESDE, HASTA);

        assertEquals(3, reporte.cantidadBoletas());
        assertEquals(6, reporte.unidadesVendidas());
        assertEquals(11800, reporte.totalVentas());
        assertEquals(2000, reporte.totalDevuelto());
        assertEquals(9800, reporte.ventaNeta());
        assertEquals(3933, reporte.ticketPromedio());
    }

    @Test
    void agrupaLasVentasPorDiaEnOrdenCronologico() {
        devuelven(List.of(
                boleta(LocalDateTime.of(2026, 11, 12, 9, 0), mermelada, 2, 2000),
                boleta(LocalDateTime.of(2026, 11, 10, 15, 0), salsa, 1, 1800),
                boleta(LocalDateTime.of(2026, 11, 10, 10, 0), mermelada, 3, 2000)), List.of());

        ReporteVentasResponse reporte = reporteService.ventas(DESDE, HASTA);

        assertEquals(2, reporte.ventasPorDia().size());
        assertEquals(LocalDate.of(2026, 11, 10), reporte.ventasPorDia().get(0).fecha());
        assertEquals(2, reporte.ventasPorDia().get(0).boletas());
        assertEquals(7800, reporte.ventasPorDia().get(0).total());
        assertEquals(LocalDate.of(2026, 11, 12), reporte.ventasPorDia().get(1).fecha());
        assertEquals(4000, reporte.ventasPorDia().get(1).total());
    }

    @Test
    void ordenaLosProductosMasVendidosPorUnidades() {
        devuelven(List.of(
                boleta(LocalDateTime.of(2026, 11, 10, 10, 0), mermelada, 3, 2000, salsa, 1, 1800),
                boleta(LocalDateTime.of(2026, 11, 11, 10, 0), mermelada, 2, 2000)), List.of());

        ReporteVentasResponse reporte = reporteService.ventas(DESDE, HASTA);

        assertEquals("Mermelada", reporte.productosMasVendidos().get(0).nombre());
        assertEquals(5, reporte.productosMasVendidos().get(0).unidades());
        assertEquals(10000, reporte.productosMasVendidos().get(0).monto());
        assertEquals("Salsa", reporte.productosMasVendidos().get(1).nombre());
    }

    @Test
    void limitaElRankingALosCincoPrimerosProductos() {
        List<Object> lineas = new ArrayList<>();
        for (long i = 1; i <= 7; i++) {
            lineas.add(Producto.builder().id(i).nombre("P" + i).build());
            lineas.add((int) i);
            lineas.add(1000);
        }
        devuelven(List.of(boleta(LocalDateTime.of(2026, 11, 10, 10, 0), lineas.toArray())), List.of());

        ReporteVentasResponse reporte = reporteService.ventas(DESDE, HASTA);

        assertEquals(5, reporte.productosMasVendidos().size());
        assertEquals("P7", reporte.productosMasVendidos().get(0).nombre());
    }

    @Test
    void sinVentasTodoQuedaEnCero() {
        devuelven(List.of(), List.of());

        ReporteVentasResponse reporte = reporteService.ventas(DESDE, HASTA);

        assertEquals(0, reporte.cantidadBoletas());
        assertEquals(0, reporte.ventaNeta());
        assertEquals(0, reporte.ticketPromedio());
        assertTrue(reporte.ventasPorDia().isEmpty());
        assertTrue(reporte.productosMasVendidos().isEmpty());
    }

    @Test
    void incluyeElDiaFinalCompletoEnLaConsulta() {
        devuelven(List.of(), List.of());

        reporteService.ventas(DESDE, HASTA);

        ArgumentCaptor<LocalDateTime> desde = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> hasta = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(boletaRepository).findByFechaBetweenOrderByFechaDesc(desde.capture(), hasta.capture());
        assertEquals(DESDE.atStartOfDay(), desde.getValue());
        assertEquals(HASTA.atTime(LocalTime.MAX), hasta.getValue());
    }

    @Test
    void sinFechasUsaLosUltimosTreintaDias() {
        devuelven(List.of(), List.of());

        ReporteVentasResponse reporte = reporteService.ventas(null, null);

        assertEquals(LocalDate.now(), reporte.hasta());
        assertEquals(LocalDate.now().minusDays(29), reporte.desde());
    }

    @Test
    void rechazaUnRangoInvertido() {
        assertThrows(ReglaNegocioException.class, () -> reporteService.ventas(HASTA, DESDE));

        verify(boletaRepository, never()).findByFechaBetweenOrderByFechaDesc(any(), any());
    }
}
