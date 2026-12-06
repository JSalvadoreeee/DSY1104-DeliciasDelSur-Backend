package cl.deliciasdelsur.backend.service;

import cl.deliciasdelsur.backend.dto.ReporteVentasResponse;
import cl.deliciasdelsur.backend.dto.ReporteVentasResponse.ProductoVendido;
import cl.deliciasdelsur.backend.dto.ReporteVentasResponse.VentaDia;
import cl.deliciasdelsur.backend.exception.ReglaNegocioException;
import cl.deliciasdelsur.backend.model.Boleta;
import cl.deliciasdelsur.backend.model.DetalleBoleta;
import cl.deliciasdelsur.backend.model.Devolucion;
import cl.deliciasdelsur.backend.model.EstadoDevolucion;
import cl.deliciasdelsur.backend.repository.BoletaRepository;
import cl.deliciasdelsur.backend.repository.DevolucionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// Reporte de ventas: totales del período, ventas por día y productos más vendidos
@Service
@RequiredArgsConstructor
public class ReporteService {

    private static final int TOP_PRODUCTOS = 5;
    private static final int DIAS_POR_DEFECTO = 30;

    private final BoletaRepository boletaRepository;
    private final DevolucionRepository devolucionRepository;

    @Transactional(readOnly = true)
    public ReporteVentasResponse ventas(LocalDate desde, LocalDate hasta) {
        LocalDate fin = hasta != null ? hasta : LocalDate.now();
        LocalDate inicio = desde != null ? desde : fin.minusDays(DIAS_POR_DEFECTO - 1L);
        if (inicio.isAfter(fin)) {
            throw new ReglaNegocioException("La fecha inicial no puede ser posterior a la fecha final");
        }

        LocalDateTime desdeHora = inicio.atStartOfDay();
        LocalDateTime hastaHora = fin.atTime(LocalTime.MAX);

        List<Boleta> boletas = boletaRepository.findByFechaBetweenOrderByFechaDesc(desdeHora, hastaHora);
        List<Devolucion> devoluciones = devolucionRepository
                .findByEstadoAndFechaResolucionBetween(EstadoDevolucion.APROBADA, desdeHora, hastaHora);

        long totalVentas = boletas.stream().mapToLong(Boleta::getTotal).sum();
        long totalDevuelto = devoluciones.stream().mapToLong(Devolucion::getMontoReembolso).sum();
        int unidades = boletas.stream()
                .flatMap(b -> b.getDetalles().stream())
                .mapToInt(DetalleBoleta::getCantidad)
                .sum();
        long ticketPromedio = boletas.isEmpty() ? 0 : totalVentas / boletas.size();

        return new ReporteVentasResponse(
                inicio, fin,
                boletas.size(), unidades,
                totalVentas, totalDevuelto, totalVentas - totalDevuelto, ticketPromedio,
                ventasPorDia(boletas),
                productosMasVendidos(boletas));
    }

    private List<VentaDia> ventasPorDia(List<Boleta> boletas) {
        // TreeMap deja los días ordenados de menor a mayor
        Map<LocalDate, long[]> porDia = new TreeMap<>();
        for (Boleta boleta : boletas) {
            long[] acumulado = porDia.computeIfAbsent(boleta.getFecha().toLocalDate(), dia -> new long[2]);
            acumulado[0]++;
            acumulado[1] += boleta.getTotal();
        }
        return porDia.entrySet().stream()
                .map(e -> new VentaDia(e.getKey(), (int) e.getValue()[0], e.getValue()[1]))
                .toList();
    }

    private List<ProductoVendido> productosMasVendidos(List<Boleta> boletas) {
        Map<Long, Acumulado> porProducto = new LinkedHashMap<>();
        for (Boleta boleta : boletas) {
            for (DetalleBoleta detalle : boleta.getDetalles()) {
                Acumulado acumulado = porProducto.computeIfAbsent(
                        detalle.getProducto().getId(), id -> new Acumulado(detalle.getProducto().getNombre()));
                acumulado.unidades += detalle.getCantidad();
                acumulado.monto += detalle.getSubtotal();
            }
        }
        return porProducto.entrySet().stream()
                .map(e -> new ProductoVendido(e.getKey(), e.getValue().nombre, e.getValue().unidades, e.getValue().monto))
                .sorted(Comparator.comparingInt(ProductoVendido::unidades).reversed()
                        .thenComparing(Comparator.comparingLong(ProductoVendido::monto).reversed()))
                .limit(TOP_PRODUCTOS)
                .toList();
    }

    private static class Acumulado {
        private final String nombre;
        private int unidades;
        private long monto;

        private Acumulado(String nombre) {
            this.nombre = nombre;
        }
    }
}
