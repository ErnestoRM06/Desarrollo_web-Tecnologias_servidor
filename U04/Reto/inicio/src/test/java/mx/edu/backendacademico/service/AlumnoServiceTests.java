package mx.edu.backendacademico.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.exception.MatriculaDuplicadaException;
import mx.edu.backendacademico.repository.AlumnoRepositoryEnMemoria;

import org.junit.jupiter.api.Test;

public class AlumnoServiceTests {

    @Test
    void dosTareasConLaMismaMatricula() throws Exception {

        var repository = new AlumnoRepositoryEnMemoria();
        var service = new AlumnoService(repository);

        String matricula = "A2026001";

        // Las dos tareas avisan que están listas.
        CountDownLatch listas = new CountDownLatch(2);

        // Las dos tareas esperan hasta recibir la señal de inicio.
        CountDownLatch inicio = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            List<Future<Boolean>> resultados = List.of(
                    executor.submit(() -> intentarCrear(
                            service, matricula, "Ana", "ana@correo.com",
                            listas, inicio
                    )),
                    executor.submit(() -> intentarCrear(
                            service, matricula, "Luis", "luis@correo.com",
                            listas, inicio
                    ))
            );

            // Espera hasta que las dos tareas estén listas.
            listas.await();

            // Libera ambas tareas para que intenten crear el alumno.
            inicio.countDown();

            // Espera el resultado de cada tarea.
            int conflictos = 0;

            for (Future<Boolean> resultado : resultados) {
                if (resultado.get()) {
                    conflictos++;
                }
            }

            // Comprueba que hubo exactamente un conflicto.
            assertEquals(1, conflictos);

            // Comprueba que solo existe un registro con esa matrícula.
            long registros = repository.buscarTodos().stream()
                    .map(Alumno::matricula)
                    .filter(matricula::equals)
                    .count();

            assertEquals(1L, registros);

        } finally {
            inicio.countDown();
            executor.shutdownNow();
        }
    }

    private boolean intentarCrear(AlumnoService service, String matricula, String nombre, String correo, CountDownLatch listas, CountDownLatch inicio) throws InterruptedException {
        listas.countDown();
        inicio.await();

        try {
            service.crear(matricula, nombre, correo);
            return false; // El registro se creó correctamente.
        } catch (MatriculaDuplicadaException ex) {
            return true;  // El intento produjo un conflicto.
        }
    }
}