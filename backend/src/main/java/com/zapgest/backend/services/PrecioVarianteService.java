package com.zapgest.backend.services;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zapgest.backend.dto.catalogo.PreciosVarianteRequest;
import com.zapgest.backend.dto.catalogo.PreciosVarianteResponse;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.repositories.VarianteRepository;

// HU-12 y HU-13: costo, precio mínimo y precio sugerido de cada variante
@Service
public class PrecioVarianteService {

    private static final Long NEGOCIO_ID = 1L;
    private static final BigDecimal MAXIMO = new BigDecimal("9999999999.99");

    private final VarianteRepository repository;

    public PrecioVarianteService(VarianteRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<PreciosVarianteResponse> listar(Long referenciaId) {
        return repository.findByReferenciaIdAndNegocioId(referenciaId, NEGOCIO_ID).stream()
                .sorted(Comparator.comparing((Variante v) -> v.getColor().getNombre())
                        .thenComparing(v -> v.getTalla().getValor())
                        .thenComparing(v -> v.getCalidad().getNombre()))
                .map(PrecioVarianteService::respuesta)
                .toList();
    }

    @Transactional
    public PreciosVarianteResponse actualizar(Long varianteId, PreciosVarianteRequest datos) {
        Variante v = repository.findById(varianteId)
                .filter(x -> NEGOCIO_ID.equals(x.getNegocioId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la variante."));
        if (datos == null) {
            throw new IllegalArgumentException("Faltan los precios.");
        }
        validar(datos.costo(), "El costo");
        validar(datos.precioMinimo(), "El precio mínimo");
        validar(datos.precioSugerido(), "El precio sugerido");
        if (datos.precioMinimo().compareTo(datos.precioSugerido()) > 0) {
            throw new IllegalArgumentException("El precio mínimo no puede ser mayor que el precio sugerido.");
        }
        v.setCostoAdquisicion(datos.costo());
        v.setPrecioMinimo(datos.precioMinimo());
        v.setPrecioSugerido(datos.precioSugerido());
        return respuesta(repository.save(v));
    }

    private static void validar(BigDecimal valor, String campo) {
        if (valor == null) {
            throw new IllegalArgumentException(campo + " es obligatorio.");
        }
        if (valor.signum() < 0) {
            throw new IllegalArgumentException(campo + " no puede ser negativo.");
        }
        if (valor.compareTo(MAXIMO) > 0) {
            throw new IllegalArgumentException(campo + " es demasiado grande.");
        }
    }

    private static PreciosVarianteResponse respuesta(Variante v) {
        return new PreciosVarianteResponse(v.getId(), v.getColor().getNombre(), v.getTalla().comoTexto(),
                v.getCalidad().getNombre(), v.getCostoAdquisicion(), v.getPrecioMinimo(), v.getPrecioSugerido());
    }
}
