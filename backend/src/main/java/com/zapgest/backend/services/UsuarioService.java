package com.zapgest.backend.services;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.zapgest.backend.dto.CrearUsuarioRequest;
import com.zapgest.backend.dto.LoginRequest;
import com.zapgest.backend.dto.UsuarioResponse;
import com.zapgest.backend.exceptions.CredencialesInvalidasException;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;

@Service
public class UsuarioService {

    private static final Long NEGOCIO_ID = 1L; // por ahora solo existe el negocio 1
    private static final int MIN_PASSWORD = 6;

    private final UsuarioRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final UbicacionRepository ubicacionRepository;

    public UsuarioService(UsuarioRepository repository, PasswordEncoder passwordEncoder,
            UbicacionRepository ubicacionRepository) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.ubicacionRepository = ubicacionRepository;
    }

    public List<UsuarioResponse> listar() {
        Map<Long, String> nombres = ubicacionRepository.findAll().stream()
                .collect(Collectors.toMap(Ubicacion::getId, Ubicacion::getNombre, (a, b) -> a));
        return repository.findAll().stream()
                .map(u -> UsuarioResponse.desde(u, u.getUbicacionId() == null ? null : nombres.get(u.getUbicacionId())))
                .toList();
    }

    public UsuarioResponse crear(CrearUsuarioRequest datos) {
        if (vacio(datos.nombre())) {
            throw new IllegalArgumentException("El nombre es obligatorio.");
        }
        if (vacio(datos.username())) {
            throw new IllegalArgumentException("El usuario es obligatorio.");
        }
        if (datos.password() == null || datos.password().length() < MIN_PASSWORD) {
            throw new IllegalArgumentException("La contraseña debe tener al menos " + MIN_PASSWORD + " caracteres.");
        }
        if (datos.rol() == null) {
            throw new IllegalArgumentException("El rol es obligatorio (DUENO, ADMIN o VENDEDOR).");
        }
        String username = datos.username().trim().toLowerCase();
        if (repository.existsByUsername(username)) {
            throw new IllegalArgumentException("Ya existe un usuario con ese nombre de usuario.");
        }

        Usuario usuario = new Usuario();
        usuario.setNegocioId(NEGOCIO_ID);
        usuario.setNombre(datos.nombre().trim());
        usuario.setUsername(username);
        usuario.setPasswordHash(passwordEncoder.encode(datos.password()));
        usuario.setRol(datos.rol());
        usuario.setActivo(true);
        // Sprint 3: Administrador y Vendedor quedan en una ubicacion activa; el Dueño no lleva
        Ubicacion ubicacion = null;
        if (datos.rol() == Rol.DUENO) {
            if (datos.ubicacionId() != null) {
                throw new IllegalArgumentException("El Dueño no se asigna a una ubicación: opera en todas.");
            }
        } else {
            ubicacion = ubicacionActiva(datos.ubicacionId());
            usuario.setUbicacionId(ubicacion.getId());
        }
        return UsuarioResponse.desde(repository.save(usuario), ubicacion == null ? null : ubicacion.getNombre());
    }

    // Sprint 3: cambiar la ubicacion de un Administrador o Vendedor (solo DUENO, ver SeguridadConfig)
    public UsuarioResponse cambiarUbicacion(Long id, Long ubicacionId) {
        Usuario usuario = repository.findById(id)
                .filter(u -> NEGOCIO_ID.equals(u.getNegocioId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró el usuario."));
        if (usuario.getRol() == Rol.DUENO) {
            throw new IllegalArgumentException("El Dueño no se asigna a una ubicación: opera en todas.");
        }
        Ubicacion ubicacion = ubicacionActiva(ubicacionId);
        usuario.setUbicacionId(ubicacion.getId());
        return UsuarioResponse.desde(repository.save(usuario), ubicacion.getNombre());
    }

    private Ubicacion ubicacionActiva(Long ubicacionId) {
        if (ubicacionId == null) {
            throw new IllegalArgumentException("Elige la ubicación donde trabaja el usuario.");
        }
        Ubicacion ubicacion = ubicacionRepository.findByIdAndNegocioId(ubicacionId, NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la ubicación."));
        if (!Boolean.TRUE.equals(ubicacion.getActiva())) {
            throw new IllegalArgumentException("La ubicación " + ubicacion.getNombre() + " está inactiva.");
        }
        return ubicacion;
    }

    // Activar o desactivar un usuario (solo DUENO, ver SeguridadConfig).
    // Un usuario inactivo no puede iniciar sesion, y su token deja de servir de inmediato
    // porque JwtAuthenticationFilter revisa "activo" en cada peticion.
    public UsuarioResponse cambiarEstado(Long id, Boolean activo, String usernameActual) {
        if (activo == null) {
            throw new IllegalArgumentException("Debes indicar si el usuario queda activo o inactivo.");
        }
        Usuario usuario = repository.findById(id)
                .filter(u -> NEGOCIO_ID.equals(u.getNegocioId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró el usuario."));

        if (!activo && usuario.getUsername().equals(usernameActual)) {
            throw new IllegalArgumentException("No puedes desactivar tu propio usuario.");
        }
        usuario.setActivo(activo);
        return UsuarioResponse.desde(repository.save(usuario));
    }

    public Usuario autenticar(LoginRequest datos) {
        if (vacio(datos.username()) || vacio(datos.password())) {
            throw new CredencialesInvalidasException();
        }
        Usuario usuario = repository.findByUsername(datos.username().trim().toLowerCase())
                .orElseThrow(CredencialesInvalidasException::new);

        // Mismo mensaje para todo: asi nadie sabe si fallo el usuario o la contraseña
        if (!Boolean.TRUE.equals(usuario.getActivo())
                || !passwordEncoder.matches(datos.password(), usuario.getPasswordHash())) {
            throw new CredencialesInvalidasException();
        }
        return usuario;
    }

    private boolean vacio(String texto) {
        return texto == null || texto.isBlank();
    }
}
