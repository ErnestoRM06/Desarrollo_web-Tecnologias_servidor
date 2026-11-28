package mx.edu.backendacademico.exception;

public class AlumnoNoEncontradoException extends RuntimeException {

    public AlumnoNoEncontradoException(Long id) {
        super("No existe el alumno con id " + id);
    }

    //RETO
    public AlumnoNoEncontradoException(String matricula) {
        super("No existe un alumno con matrícula " + matricula);
    }
}