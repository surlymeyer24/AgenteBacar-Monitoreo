package com.bacarsa.inventario.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Credenciales en claro de un NVR o cámara. Solo se devuelve por el endpoint
 * {@code /{id}/credenciales}, restringido a ADMINISTRADOR.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CredencialesDTO {
    private String usuario;
    /** Nunca en {@code toString()}: si alguien loguea el DTO, la contraseña no debe quedar en los logs. */
    @ToString.Exclude
    private String password;
    /** false si el valor guardado no se pudo descifrar con las claves configuradas; en ese caso {@code password} es null. */
    private boolean descifrable = true;
}
