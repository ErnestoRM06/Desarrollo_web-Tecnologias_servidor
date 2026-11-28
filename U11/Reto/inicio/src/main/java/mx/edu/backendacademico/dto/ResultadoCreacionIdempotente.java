
package mx.edu.backendacademico.dto;

public record ResultadoCreacionIdempotente(
        String respuestaJson,
        String location,
        int statusCode
) {}