
package mx.edu.backendacademico.service;

// Coordina los casos de uso y conserva las reglas fuera del transporte HTTP.

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.dto.AlumnoMapper;
import mx.edu.backendacademico.dto.ResultadoCreacionIdempotente;
import mx.edu.backendacademico.exception.AlumnoNoEncontradoException;
import mx.edu.backendacademico.exception.MatriculaDuplicadaException;
import mx.edu.backendacademico.exception.OperacionAcademicaException;
import mx.edu.backendacademico.repository.AlumnoRepository;
import mx.edu.backendacademico.repository.IdempotenciaRepository;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AlumnoService {

    private final AlumnoRepository repository;
    private final IdempotenciaRepository idempotenciaRepository;
    private final JsonMapper objectMapper;

    public AlumnoService(
            AlumnoRepository repository,
            IdempotenciaRepository idempotenciaRepository,
            JsonMapper objectMapper) {

        this.repository = repository;
        this.idempotenciaRepository = idempotenciaRepository;
        this.objectMapper = objectMapper;
    }

    public List<Alumno> listar() {
        return repository.buscarTodos();
    }

    public Alumno buscar(Long id) {
        return repository.buscarPorId(id)
                .orElseThrow(() -> new AlumnoNoEncontradoException(id));
    }

    // Método anterior de creación, conservado para otros posibles usos.
    @Transactional
    public Alumno crear(String matricula, String nombre, String correo) {
        if (repository.existePorMatricula(matricula)) {
            throw new MatriculaDuplicadaException(matricula);
        }

        return repository.guardar(
                new Alumno(null, matricula, nombre, correo, EstatusAlumno.ACTIVO)
        );
    }

    // Nueva operación de creación con idempotencia.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ResultadoCreacionIdempotente crearIdempotente(
            String clave,
            String matricula,
            String nombre,
            String correo) {

        if (clave == null || clave.isBlank() || clave.length() > 200) {
            throw new OperacionAcademicaException(
                    "CLAVE_IDEMPOTENCIA_INVALIDA",
                    "La clave de idempotencia es obligatoria y debe tener como máximo 200 caracteres"
            );
        }

        // Construimos el objeto para utilizar la matrícula canónica del dominio.
        var nuevo = new Alumno(
                null,
                matricula,
                nombre,
                correo,
                EstatusAlumno.ACTIVO
        );

        // La huella se calcula a partir del contenido, no de la clave.
        String huella = calcularHuella(nuevo);

        // Intentamos reservar la clave en PostgreSQL.
        boolean nuevaClave = idempotenciaRepository.reservar(clave, huella);

        if (!nuevaClave) {

            // La clave ya existe: recuperamos la operación anterior.
            var anterior = idempotenciaRepository.buscar(clave)
                    .orElseThrow(() -> new IllegalStateException(
                            "No se encontró el registro de idempotencia"
                    ));

            // Una misma clave no puede representar dos contenidos.
            if (!anterior.huella().equals(huella)) {
                throw new OperacionAcademicaException(
                        "CLAVE_IDEMPOTENCIA_REUTILIZADA",
                        "La clave de idempotencia ya fue utilizada con otro contenido"
                );
            }

            // Si coincide, reproducimos la respuesta original.
            if (anterior.respuestaJson() == null ||
                    anterior.location() == null ||
                    anterior.statusCode() == null) {

                throw new IllegalStateException(
                        "El registro de idempotencia está incompleto"
                );
            }

            return new ResultadoCreacionIdempotente(
                    anterior.respuestaJson(),
                    anterior.location(),
                    anterior.statusCode()
            );
        }

        // Primera solicitud con esta clave.
        // Comprobamos que la matrícula no exista.
        if (repository.existePorMatricula(nuevo.matricula())) {
            throw new MatriculaDuplicadaException(nuevo.matricula());
        }

        // Guardamos el alumno en PostgreSQL mediante el repositorio JPA.
        Alumno creado = repository.guardar(nuevo);

        // Construimos y serializamos la respuesta original.
        String respuestaJson;

        try {
            respuestaJson = objectMapper.writeValueAsString(
                    AlumnoMapper.toResponse(creado)
            );
        } catch (JacksonException e) {
            throw new IllegalStateException(
                    "No se pudo serializar la respuesta del alumno", e
            );
        }

        String location = "/api/v1/alumnos/" + creado.id();

        // Guardamos la respuesta en el mismo registro de idempotencia.
        idempotenciaRepository.completar(
                clave,
                respuestaJson,
                location,
                201
        );

        return new ResultadoCreacionIdempotente(
                respuestaJson,
                location,
                201
        );
    }

    // Calcula SHA-256 a partir de los campos canónicos del alumno.
    private String calcularHuella(Alumno alumno) {

        String contenido =
                campo(alumno.matricula()) +
                        campo(alumno.nombre()) +
                        campo(alumno.correo());

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            byte[] resultado = digest.digest(
                    contenido.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(resultado);

        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(
                    "No está disponible el algoritmo SHA-256", ex
            );
        }
    }

    // Añade la longitud para evitar ambigüedades al concatenar campos.
    private String campo(String valor) {
        return valor.length() + ":" + valor;
    }

    @Transactional
    public Alumno actualizar(Long id, String nombre, String correo) {
        var actual = buscar(id);

        return repository.guardar(
                new Alumno(id, actual.matricula(), nombre, correo, actual.estatus())
        );
    }

    @Transactional
    public void eliminar(Long id) {
        buscar(id);
        repository.eliminarPorId(id);
    }
}
