
package mx.edu.backendacademico.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class IdempotenciaAlumnoTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private String contenido(String matricula, String nombre, String correo) {
        return """
            {
                "matricula": "%s",
                "nombre": "%s",
                "correo": "%s"
            }
            """.formatted(matricula, nombre, correo);
    }

    private MvcResult solicitar(String clave, String datos) throws Exception {
        return mvc.perform(post("/api/v1/alumnos")
                        .header("Idempotency-Key", clave)
                        .with(httpBasic("docente", "docente123"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(datos))
                .andReturn();
    }

    private long contarAlumnos(String matricula) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM alumnos WHERE matricula = ?",
                Long.class,
                matricula);
    }

    @Test
    void dosSolicitudesSimultaneasConLaMismaClaveCreanUnSoloAlumno()
            throws Exception {

        String clave = "idem-" + UUID.randomUUID();

        String datos = contenido(
                "E001", "Carlos", "carlos@u.mx");

        var preparados = new CountDownLatch(2);
        var inicio = new CountDownLatch(1);

        try (var ejecutor = Executors.newFixedThreadPool(2)) {

            var tarea1 = ejecutor.submit(() -> {
                preparados.countDown();
                if (!inicio.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("No se liberó la barrera");
                }
                return solicitar(clave, datos);
            });

            var tarea2 = ejecutor.submit(() -> {
                preparados.countDown();
                if (!inicio.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("No se liberó la barrera");
                }
                return solicitar(clave, datos);
            });

            assertTrue(preparados.await(10, TimeUnit.SECONDS));
            inicio.countDown();

            MvcResult respuesta1 = tarea1.get(30, TimeUnit.SECONDS);
            MvcResult respuesta2 = tarea2.get(30, TimeUnit.SECONDS);

            assertEquals(201, respuesta1.getResponse().getStatus());
            assertEquals(201, respuesta2.getResponse().getStatus());

            assertEquals(
                    respuesta1.getResponse().getContentAsString(),
                    respuesta2.getResponse().getContentAsString());

            assertEquals(
                    respuesta1.getResponse().getHeader("Location"),
                    respuesta2.getResponse().getHeader("Location"));
        }

        assertEquals(1, contarAlumnos("E001"));
    }

    @Test
    void mismaClaveConContenidoDiferenteProduceConflicto()
            throws Exception {

        String clave = "idem-" + UUID.randomUUID();

        String matricula1 = "E002";
        String matricula2 = "E003";

        String datos1 = contenido(
                matricula1, "Ana", "ana@u.mx");

        String datos2 = contenido(
                matricula2, "Bruno", "bruno@u.mx");

        MvcResult primera = solicitar(clave, datos1);
        MvcResult segunda = solicitar(clave, datos2);

        assertEquals(201, primera.getResponse().getStatus());
        assertEquals(409, segunda.getResponse().getStatus());

        assertEquals(1, contarAlumnos(matricula1));
        assertEquals(0, contarAlumnos(matricula2));
    }
}
