package com.zapgest.backend.repositories;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.zapgest.backend.models.AjusteInventario;

public interface AjusteInventarioRepository extends JpaRepository<AjusteInventario, Long> {

    // Las ultimas 100 correcciones, la mas nueva primero
    List<AjusteInventario> findTop100ByNegocioIdOrderByIdDesc(Long negocioId);
}
