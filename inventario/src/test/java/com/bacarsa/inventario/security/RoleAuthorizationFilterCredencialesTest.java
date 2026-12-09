package com.bacarsa.inventario.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.bacarsa.inventario.models.Rol;
import com.bacarsa.inventario.models.Usuario;
import com.bacarsa.inventario.repository.UsuarioRepository;

/** Regla de rol de las credenciales en claro de NVR/cámaras (solo ADMINISTRADOR, incluso en GET). */
@ExtendWith(MockitoExtension.class)
class RoleAuthorizationFilterCredencialesTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    private int status(String uid, Rol rol, String metodo, String ruta) throws Exception {
        if (rol != null) {
            Usuario u = new Usuario();
            u.setId(uid);
            u.setRol(rol);
            u.setActivo(true);
            when(usuarioRepository.findById(uid)).thenReturn(Optional.of(u));
        } else {
            // Sin documento en `usuarios`: el filtro lo trata como VISUALIZADOR.
            when(usuarioRepository.findById(uid)).thenReturn(Optional.empty());
        }
        MockHttpServletRequest req = new MockHttpServletRequest(metodo, ruta);
        req.setServletPath(ruta);
        req.setAttribute("uid", uid);
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        new RoleAuthorizationFilter(usuarioRepository).doFilter(req, res, chain);
        // Si el filtro dejó pasar, la cadena recibió la request.
        return chain.getRequest() != null ? 200 : res.getStatus();
    }

    @Test
    void administradorPuedePedirCredenciales() throws Exception {
        assertEquals(200, status("a", Rol.ADMINISTRADOR, "GET", "/api/nvrs/NVR-1/credenciales"));
        assertEquals(200, status("a", Rol.ADMINISTRADOR, "GET", "/api/camaras/CAM-1/credenciales"));
    }

    @Test
    void usuarioNoPuedePedirCredenciales() throws Exception {
        assertEquals(403, status("u", Rol.USUARIO, "GET", "/api/nvrs/NVR-1/credenciales"));
        assertEquals(403, status("u", Rol.USUARIO, "GET", "/api/camaras/CAM-1/credenciales"));
    }

    @Test
    void visualizadorYCuentaSinPerfilNoPuedenPedirCredenciales() throws Exception {
        assertEquals(403, status("v", Rol.VISUALIZADOR, "GET", "/api/nvrs/NVR-1/credenciales"));
        assertEquals(403, status("sin-perfil", null, "GET", "/api/camaras/CAM-1/credenciales"));
    }

    @Test
    void elRestoDeLosGetSigueIgual() throws Exception {
        assertEquals(200, status("v", Rol.VISUALIZADOR, "GET", "/api/nvrs"));
        assertEquals(200, status("v", Rol.VISUALIZADOR, "GET", "/api/camaras/CAM-1"));
        assertEquals(200, status("u", Rol.USUARIO, "GET", "/api/nvrs/NVR-1"));
    }

    @Test
    void detectaSoloLaRutaDeCredenciales() {
        assertTrue(RoleAuthorizationFilter.isCredencialesPath("/api/nvrs/NVR-1/credenciales"));
        assertTrue(RoleAuthorizationFilter.isCredencialesPath("/api/camaras/CAM-1/credenciales/"));
        assertFalse(RoleAuthorizationFilter.isCredencialesPath("/api/nvrs/NVR-1"));
        assertFalse(RoleAuthorizationFilter.isCredencialesPath("/api/nvrs/NVR-1/camaras"));
        assertFalse(RoleAuthorizationFilter.isCredencialesPath("/api/otro/NVR-1/credenciales"));
    }
}
