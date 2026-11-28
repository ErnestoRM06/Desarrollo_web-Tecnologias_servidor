package mx.edu.backendacademico.repository.jpa;

import java.util.Optional;

// Spring Data construye una implementación a partir de la interfaz y sus consultas.
import org.springframework.data.jpa.repository.JpaRepository;
public interface AlumnoSpringDataRepository extends JpaRepository<AlumnoEntity, Long> {
    boolean existsByMatriculaIgnoreCase(String matricula);
    Optional<AlumnoEntity> findByMatriculaIgnoreCase(String matricula);   //RETO
}
