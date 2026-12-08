package cl.deliciasdelsur.backend.security;

import cl.deliciasdelsur.backend.controller.ReporteController;
import cl.deliciasdelsur.backend.dto.ReporteVentasResponse;
import cl.deliciasdelsur.backend.service.ReporteService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReporteController.class)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JwtService.class,
        RestAuthEntryPoint.class,
        RestAccessDeniedHandler.class
})
class SeguridadRolesTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReporteService reporteService;

    @MockitoBean
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void rechazaCon401CuandoNoHayToken() throws Exception {
        mockMvc.perform(get("/api/v1/reportes/ventas"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("Credenciales inválidas o sesión vencida"));
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void rechazaCon403AlRolClienteEnReportes() throws Exception {
        mockMvc.perform(get("/api/v1/reportes/ventas"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.mensaje").value("No tienes permisos para realizar esta acción"));
    }

    @Test
    @WithMockUser(roles = "VENDEDOR")
    void rechazaCon403AlRolVendedorEnReportes() throws Exception {
        mockMvc.perform(get("/api/v1/reportes/ventas"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void permiteAccesoCon200AlRolAdministrador() throws Exception {
        when(reporteService.ventas(any(), any())).thenReturn(
                new ReporteVentasResponse(LocalDate.now().minusDays(29), LocalDate.now(), 0, 0, 0, 0, 0, 0, List.of(), List.of())
        );

        mockMvc.perform(get("/api/v1/reportes/ventas"))
                .andExpect(status().isOk());
    }
}