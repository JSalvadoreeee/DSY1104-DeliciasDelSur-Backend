package cl.deliciasdelsur.backend.dto;

import java.time.LocalDate;
import java.util.List;

// Resumen de ventas de un período; la venta neta descuenta las devoluciones aprobadas en ese mismo período
public record ReporteVentasResponse(
        LocalDate desde,
        LocalDate hasta,
        int cantidadBoletas,
        int unidadesVendidas,
        long totalVentas,
        long totalDevuelto,
        long ventaNeta,
        long ticketPromedio,
        List<VentaDia> ventasPorDia,
        List<ProductoVendido> productosMasVendidos
) {
    public record VentaDia(LocalDate fecha, int boletas, long total) {
    }

    public record ProductoVendido(Long productoId, String nombre, int unidades, long monto) {
    }
}
