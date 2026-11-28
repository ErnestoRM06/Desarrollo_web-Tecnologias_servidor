package mx.edu.backendacademico.repository;

import static org.junit.jupiter.api.Assertions.*;
import mx.edu.backendacademico.domain.*;
import mx.edu.backendacademico.exception.OperacionAcademicaException;
import mx.edu.backendacademico.repository.jpa.*;
import mx.edu.backendacademico.service.InscripcionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.sql.SQLException;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.Locale;

@SpringBootTest
@Testcontainers
class PostgresIntegrationTest {
    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        // Un puerto efímero impide depender de una base compartida de tu equipo.
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired AlumnoSpringDataRepository alumnos;
    @Autowired MateriaRepository materias;
    @Autowired InscripcionRepository inscripciones;
    @Autowired InscripcionService servicio;

    @Test void noSobrepasaElCupoNiRepiteUnaInscripcion() {
        var a = alumnos.saveAndFlush(new AlumnoEntity(new Alumno(null, "P1", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO)));
        var b = alumnos.saveAndFlush(new AlumnoEntity(new Alumno(null, "P2", "Emmy", "emmy@u.mx", EstatusAlumno.ACTIVO)));
        var materia = materias.saveAndFlush(new MateriaEntity("P101", "Pruebas", 4, 1));
        servicio.inscribir(a.getId(), materia.getId());
        var repetida = assertThrows(OperacionAcademicaException.class, () -> servicio.inscribir(a.getId(), materia.getId()));
        assertEquals("INSCRIPCION_DUPLICADA", repetida.getCodigo());
        var llena = assertThrows(OperacionAcademicaException.class, () -> servicio.inscribir(b.getId(), materia.getId()));
        assertEquals("SIN_CUPO", llena.getCodigo());
        // Las llamadas anteriores pasaron por el proxy real y terminaron su transacción.
        assertEquals(1, inscripciones.countByMateriaId(materia.getId()));
    }


    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void postgresRechazaMatriculaDuplicada() {

        String matricula = ("U" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 10))
                .toUpperCase(Locale.ROOT);

        TransactionTemplate transaccion =
                new TransactionTemplate(transactionManager);

        transaccion.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );

        // Primera escritura: INSERT directo en PostgreSQL.
        transaccion.executeWithoutResult(status ->
                jdbc.update(
                        """
                        INSERT INTO alumnos
                            (matricula, nombre, correo, estatus)
                        VALUES (?, ?, ?, ?)
                        """,
                        matricula,
                        "Alumno Uno",
                        "uno@test.mx",
                        "ACTIVO"
                )
        );

        // Comprobamos que la primera fila realmente quedó almacenada.
        Long antes = jdbc.queryForObject(
                "SELECT COUNT(*) FROM alumnos WHERE matricula = ?",
                Long.class,
                matricula
        );

        assertEquals(1L, antes, "La primera inserción debe existir");

        // Segunda escritura: misma matrícula, pero en otra transacción.
        DataIntegrityViolationException excepcion = assertThrows(
                DataIntegrityViolationException.class,
                () -> transaccion.executeWithoutResult(status ->
                        jdbc.update(
                                """
                                INSERT INTO alumnos
                                    (matricula, nombre, correo, estatus)
                                VALUES (?, ?, ?, ?)
                                """,
                                matricula,
                                "Alumno Dos",
                                "dos@test.mx",
                                "ACTIVO"
                        )
                )
        );

        SQLException errorSql = buscarSQLException(excepcion);

        assertNotNull(errorSql);
        assertEquals("23505", errorSql.getSQLState());

        assertTrue(
                errorSql.getMessage().contains("uk_alumnos_matricula"),
                "Debe fallar específicamente la restricción UNIQUE"
        );

        // Consulta directa después del rollback de la segunda transacción.
        Long despues = jdbc.queryForObject(
                "SELECT COUNT(*) FROM alumnos WHERE matricula = ?",
                Long.class,
                matricula
        );

        assertEquals(
                1L,
                despues,
                "Debe permanecer la primera fila y rechazarse la segunda"
        );
    }

    private SQLException buscarSQLException(Throwable error) {
        while (error != null) {
            if (error instanceof SQLException sql) {
                return sql;
            }
            error = error.getCause();
        }
        return null;
    }
}