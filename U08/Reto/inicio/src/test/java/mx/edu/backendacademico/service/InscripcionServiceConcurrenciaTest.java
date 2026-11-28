
package mx.edu.backendacademico.service;

import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.exception.OperacionAcademicaException;
import mx.edu.backendacademico.repository.jpa.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;
import java.util.concurrent.*;
import java.util.stream.Stream;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class InscripcionServiceConcurrenciaTest {

    @Autowired
    private InscripcionService servicio;

    @Autowired
    private MateriaRepository materias;

    @Autowired
    private AlumnoSpringDataRepository alumnos;

    @Autowired
    private InscripcionRepository inscripciones;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void dosAdmisionesSimultaneasSoloPermitenUnLugar() throws Exception {

        // Identificador para evitar conflictos al repetir la prueba.
        String sufijo = UUID.randomUUID()
                .toString().replace("-", "").substring(0, 8);

        // 1. Crear materia con un solo lugar.
        MateriaEntity materia = materias.saveAndFlush(
                new MateriaEntity(
                        "CONC" + sufijo,
                        "Materia de concurrencia",
                        8,
                        1
                )
        );

        Long materiaId = materia.getId();

        // 2. Crear dos alumnos activos diferentes.
        AlumnoEntity alumnoA = alumnos.saveAndFlush(
                new AlumnoEntity(
                        new Alumno(
                                null,
                                "A" + sufijo,
                                "Alumno A",
                                "alumnoa" + sufijo + "@test.mx",
                                EstatusAlumno.ACTIVO
                        )
                )
        );

        AlumnoEntity alumnoB = alumnos.saveAndFlush(
                new AlumnoEntity(
                        new Alumno(
                                null,
                                "B" + sufijo,
                                "Alumno B",
                                "alumnob" + sufijo + "@test.mx",
                                EstatusAlumno.ACTIVO
                        )
                )
        );

        Long alumnoAId = alumnoA.getId();
        Long alumnoBId = alumnoB.getId();

        // 3. Preparar dos tareas y coordinar su inicio.
        CountDownLatch preparados = new CountDownLatch(2);
        CountDownLatch iniciar = new CountDownLatch(1);

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        try {
            Callable<Resultado> tareaA = () ->
                    ejecutarInscripcion(
                            alumnoAId, materiaId, preparados, iniciar
                    );

            Callable<Resultado> tareaB = () ->
                    ejecutarInscripcion(
                            alumnoBId, materiaId, preparados, iniciar
                    );

            Future<Resultado> futuroA = executor.submit(tareaA);
            Future<Resultado> futuroB = executor.submit(tareaB);

            // Esperar a que ambas tareas estén preparadas.
            assertTrue(
                    preparados.await(10, SECONDS),
                    "Las dos tareas no llegaron al punto de inicio"
            );

            // Liberar ambas tareas prácticamente al mismo tiempo.
            iniciar.countDown();

            Resultado resultadoA = futuroA.get(20, SECONDS);
            Resultado resultadoB = futuroB.get(20, SECONDS);

            // 4. Comprobar los resultados.
            long exitosas = Stream.of(resultadoA, resultadoB)
                    .filter(r -> r.error() == null)
                    .count();

            long rechazadas = Stream.of(resultadoA, resultadoB)
                    .filter(r -> r.error() != null)
                    .count();

            assertEquals(1, exitosas,
                    "Debe existir exactamente una inscripción exitosa");

            assertEquals(1, rechazadas,
                    "Debe rechazarse exactamente una inscripción");

            Resultado rechazo = resultadoA.error() != null
                    ? resultadoA : resultadoB;

            assertInstanceOf(
                    OperacionAcademicaException.class,
                    rechazo.error()
            );

            assertEquals(
                    "La materia no tiene cupo disponible",
                    rechazo.error().getMessage()
            );

            // 5. Verificar el resultado directamente en PostgreSQL.
            assertEquals(
                    1L,
                    inscripciones.countByMateriaId(materiaId),
                    "PostgreSQL debe conservar exactamente una inscripción"
            );

        } finally {
            executor.shutdownNow();
            executor.awaitTermination(10, SECONDS);

            // Limpiar únicamente los datos creados por esta prueba.
            jdbc.update(
                    "DELETE FROM inscripciones WHERE materia_id = ?",
                    materiaId
            );

            alumnos.deleteAllById(
                    java.util.List.of(alumnoAId, alumnoBId)
            );

            materias.deleteById(materiaId);
        }
    }

    private Resultado ejecutarInscripcion(
            Long alumnoId,
            Long materiaId,
            CountDownLatch preparados,
            CountDownLatch iniciar
    ) throws InterruptedException {

        preparados.countDown();

        // Las dos tareas esperan hasta recibir la señal de inicio.
        if (!iniciar.await(10, SECONDS)) {
            throw new IllegalStateException(
                    "No se recibió la señal de inicio"
            );
        }

        try {
            Long id = servicio.inscribir(alumnoId, materiaId);
            return new Resultado(id, null);

        } catch (RuntimeException ex) {
            return new Resultado(null, ex);
        }
    }

    private record Resultado(
            Long idInscripcion,
            RuntimeException error
    ) {}
}
