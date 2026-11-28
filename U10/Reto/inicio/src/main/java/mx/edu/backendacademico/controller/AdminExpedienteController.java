package mx.edu.backendacademico.controller;

import mx.edu.backendacademico.dto.AlumnoMapper;
import mx.edu.backendacademico.dto.AlumnoResponse;
import mx.edu.backendacademico.service.AlumnoService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/alumnos")
public class AdminExpedienteController {

    private final AlumnoService service;

    public AdminExpedienteController(AlumnoService service) {
        this.service = service;
    }

    @GetMapping("/{id}/expediente")
    public AlumnoResponse consultarExpediente(@PathVariable Long id) {
        return AlumnoMapper.toResponse(service.buscar(id));
    }
}