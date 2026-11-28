package mx.edu.backendacademico.dto;

// Define exclusivamente los campos que el cliente puede enviar al crear.

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;

public record CrearAlumnoRequest(@NotBlank @Size(max = 30) @Pattern(regexp = "^\\S+$", message = "La matrícula no debe contener espacios") String matricula, @NotBlank @Size(min = 3, max = 120) String nombre, @NotBlank @Email @Size(max = 160) String correo) {}
