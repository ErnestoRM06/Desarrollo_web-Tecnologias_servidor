package mx.edu.backendacademico.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import mx.edu.backendacademico.config.SecurityConfig;
import mx.edu.backendacademico.domain.*;
import mx.edu.backendacademico.service.AlumnoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import java.util.Optional;

@WebMvcTest(controllers = {
        AlumnoController.class,
        ExpedienteController.class,
        AdminExpedienteController.class
})
@Import(SecurityConfig.class)
class SeguridadTest {
    @Autowired MockMvc mvc;
    @MockitoBean AlumnoService service;
    private static final String DATOS = """
        {"matricula":"S1","nombre":"Ada","correo":"ada@u.mx"}
        """;

    @Test void sinCredencialesRecibe401() throws Exception {
        mvc.perform(get("/api/v1/alumnos")).andExpect(status().isUnauthorized());
    }

    @Test void alumnoNoPuedeCrearAunqueTengaCsrf() throws Exception {
        // Token correcto: el 403 de esta prueba se debe al rol.
        mvc.perform(post("/api/v1/alumnos").with(httpBasic("alumno", "alumno123"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(DATOS))
                .andExpect(status().isForbidden());
    }

    @Test void docenteSinCsrfRecibe403() throws Exception {
        // Rol correcto: esta vez falta la protección de origen de la operación.
        mvc.perform(post("/api/v1/alumnos").with(httpBasic("docente", "docente123"))
                        .contentType(MediaType.APPLICATION_JSON).content(DATOS))
                .andExpect(status().isForbidden());
    }

    @Test void docenteConCsrfPuedeCrear() throws Exception {
        when(service.crear(anyString(), anyString(), anyString())).thenReturn(
                new Alumno(1L, "S1", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));
        mvc.perform(post("/api/v1/alumnos").with(httpBasic("docente", "docente123"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(DATOS))
                .andExpect(status().isCreated());
    }


    //RETO
    @Test
    void alumnoA001ConsultaSuPropioExpediente() throws Exception {
        when(service.buscarPorMatricula("A001")).thenReturn(
                Optional.of(new Alumno(
                        1L, "A001", "Ana", "ana@u.mx", EstatusAlumno.ACTIVO)));

        mvc.perform(get("/api/v1/alumnos/mi-expediente")
                        .with(httpBasic("A001", "A001123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matricula").value("A001"));

        verify(service).buscarPorMatricula("A001");
    }

    @Test
    void alumnoA002ConsultaSuPropioExpediente() throws Exception {
        when(service.buscarPorMatricula("A002")).thenReturn(
                Optional.of(new Alumno(
                        2L, "A002", "Bruno", "bruno@u.mx", EstatusAlumno.ACTIVO)));

        mvc.perform(get("/api/v1/alumnos/mi-expediente")
                        .with(httpBasic("A002", "A002123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matricula").value("A002"));

        verify(service).buscarPorMatricula("A002");
        verify(service, never()).buscarPorMatricula("A001");
    }

    @Test
    void alumnoSinExpedienteRecibe404() throws Exception {
        when(service.buscarPorMatricula("alumno")).thenReturn(Optional.empty());

        mvc.perform(get("/api/v1/alumnos/mi-expediente")
                        .with(httpBasic("alumno", "alumno123")))
                .andExpect(status().isNotFound());
    }

    @Test
    void administradorNoPuedeUsarLaRutaDeMiExpediente() throws Exception {
        mvc.perform(get("/api/v1/alumnos/mi-expediente")
                        .with(httpBasic("admin", "admin123")))
                .andExpect(status().isForbidden());
    }

    @Test
    void administradorPuedeConsultarExpedienteDeCualquierAlumno() throws Exception {
        when(service.buscar(1L)).thenReturn(
                new Alumno(1L, "A001", "Ana", "ana@u.mx", EstatusAlumno.ACTIVO));

        mvc.perform(get("/api/v1/admin/alumnos/1/expediente")
                        .with(httpBasic("admin", "admin123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matricula").value("A001"));

        verify(service).buscar(1L);
    }

    @Test
    void alumnoNoPuedeUsarLaRutaAdministrativa() throws Exception {
        mvc.perform(get("/api/v1/admin/alumnos/1/expediente")
                        .with(httpBasic("A002", "A002123")))
                .andExpect(status().isForbidden());
    }
}