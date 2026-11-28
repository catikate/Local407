package com.example.demo.exception;

import org.hibernate.TransientObjectException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessApiUsageException;

/** La petición está permitida, pero choca con el estado actual (409). El mensaje llega al cliente. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }

    /**
     * Ejecuta un borrado y, si falla porque quedan datos vinculados, lo explica. Según lo que
     * haya cargado la petición, el rechazo llega de la base de datos o antes, de Hibernate.
     */
    public static void siQuedanDatosVinculados(Runnable borrado, String mensaje) {
        try {
            borrado.run();
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException(mensaje);
        } catch (InvalidDataAccessApiUsageException e) {
            if (!e.contains(TransientObjectException.class)) {
                throw e;
            }
            throw new ConflictException(mensaje);
        }
    }
}
