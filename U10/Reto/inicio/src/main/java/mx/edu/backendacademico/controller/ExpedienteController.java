package mx.edu.backendacademico.controller;

import java.security.Principal;
import mx.edu.backendacademico.dto.AlumnoMapper;
import mx.edu.backendacademico.dto.AlumnoResponse;
import mx.edu.backendacademico.exception.AlumnoNoEncontradoException;
import mx.edu.backendacademico.service.AlumnoService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/alumnos")
public class ExpedienteController {

    private final AlumnoService service;

    public ExpedienteController(AlumnoService service) {
        this.service = service;
    }

    @GetMapping("/mi-expediente")
    public AlumnoResponse miExpediente(Principal principal) {
        var alumno = service.buscarPorMatricula(principal.getName())
                .orElseThrow(() ->
                        new AlumnoNoEncontradoException(principal.getName()));

        return AlumnoMapper.toResponse(alumno);
    }
}