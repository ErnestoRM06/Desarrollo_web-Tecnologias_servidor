package mx.edu.backendacademico.repository;

import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class IdempotenciaRepository {

    private final JdbcTemplate jdbc;

    public IdempotenciaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Intenta registrar la clave.
    // Devuelve true si esta solicitud consiguió reservarla.
    // Devuelve false si otra operación ya la había registrado.
    public boolean reservar(String clave, String huella) {
        String sql = """
            INSERT INTO claves_idempotencia (clave, huella)
            VALUES (?, ?)
            ON CONFLICT (clave) DO NOTHING
            """;

        return jdbc.update(sql, clave, huella) == 1;
    }

    // Recupera la información de una operación anterior.
    public Optional<RegistroIdempotencia> buscar(String clave) {
        String sql = """
            SELECT huella, respuesta_json, location, status_code
            FROM claves_idempotencia
            WHERE clave = ?
            """;

        return jdbc.query(sql, (rs, rowNum) ->
                new RegistroIdempotencia(
                        rs.getString("huella"),
                        rs.getString("respuesta_json"),
                        rs.getString("location"),
                        (Integer) rs.getObject("status_code")
                ), clave
        ).stream().findFirst();
    }

    // Completa el registro una vez que el alumno fue creado.
    public void completar(
            String clave,
            String respuestaJson,
            String location,
            int statusCode) {

        String sql = """
            UPDATE claves_idempotencia
            SET respuesta_json = ?,
                location = ?,
                status_code = ?
            WHERE clave = ?
            """;

        int actualizados = jdbc.update(
                sql,
                respuestaJson,
                location,
                statusCode,
                clave
        );

        if (actualizados != 1) {
            throw new IllegalStateException(
                    "No se pudo completar el registro de idempotencia"
            );
        }
    }

    // Representa una operación que ya está registrada.
    public record RegistroIdempotencia(
            String huella,
            String respuestaJson,
            String location,
            Integer statusCode
    ) {}
}
