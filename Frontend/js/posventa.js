// Devoluciones y garantías dentro del detalle de una venta (historial-ventas.html). Solo Dueño y Administrador.
// API: GET y POST /ventas/{id}/posventa { lineaId, tipo: DEVOLUCION|GARANTIA, cantidad, ubicacionId, motivo }
// DEVOLUCION: los pares vuelven al stock y se devuelve precio x cantidad. GARANTIA: sale un par igual de reemplazo.
function montarPosventa(caja, venta, ubicaciones) {
    if (!caja) return;
    const esc = t => { const d = document.createElement("div"); d.textContent = t ?? ""; return d.innerHTML.replace(/"/g, "&quot;"); };
    const dinero = n => "$" + miles(n ?? 0);
    const prod = l => `${l.marca ?? ""} ${l.modelo} · ${l.color} · ${l.talla} · ${l.calidad}`.trim();
    const opcUbic = ubicaciones.map(u => `<option value="${u.id}">${esc(u.nombre)}</option>`).join("");

    caja.innerHTML = `<h4>Devolución o garantía</h4>
        <form class="form-posventa" novalidate>
            <select class="pv-linea" aria-label="Producto">${venta.lineas.map(l =>
                `<option value="${l.lineaId}" data-ubicacion="${l.ubicacionId}">${esc(prod(l))} (${l.cantidad})</option>`).join("")}</select>
            <select class="pv-tipo" aria-label="Tipo">
                <option value="DEVOLUCION">Devolución (vuelve al stock, se devuelve el dinero)</option>
                <option value="GARANTIA">Garantía (se entrega un par igual)</option>
            </select>
            <input class="pv-cantidad" type="text" inputmode="numeric" placeholder="Cantidad" aria-label="Cantidad">
            <select class="pv-ubicacion" aria-label="Ubicación">${opcUbic}</select>
            <input class="pv-motivo" type="text" maxlength="255" placeholder="Motivo" aria-label="Motivo">
            <button type="submit">Registrar</button>
            <p class="mensaje" role="status"></p>
        </form>
        <table><thead><tr><th>Tipo</th><th>Producto</th><th>Cant.</th><th>Ubicación</th><th>Devuelto</th><th>Motivo</th><th>Quién</th></tr></thead>
        <tbody class="pv-lista"><tr><td colspan="7">Cargando…</td></tr></tbody></table>`;

    const $ = s => caja.querySelector(s);
    const msg = (t, tipo) => { $(".mensaje").textContent = t; $(".mensaje").className = "mensaje " + (tipo || ""); };
    const fijarUbicacion = () => { $(".pv-ubicacion").value = $(".pv-linea").selectedOptions[0]?.dataset.ubicacion ?? ""; };
    fijarUbicacion();
    $(".pv-linea").addEventListener("change", fijarUbicacion);
    caja.addEventListener("click", e => e.stopPropagation()); // que clic en el formulario no cierre el detalle

    async function cargar() {
        try {
            const lista = await apiFetch(`/ventas/${venta.id}/posventa`);
            $(".pv-lista").innerHTML = lista.map(p => `<tr><td>${p.tipo === "DEVOLUCION" ? "Devolución" : "Garantía"}</td>
                <td>${esc(p.producto)}</td><td>${p.cantidad}</td><td>${esc(p.ubicacion)}</td><td>${dinero(p.montoDevuelto)}</td>
                <td>${esc(p.motivo)}</td><td>${esc(p.usuario)}</td></tr>`).join("")
                || '<tr><td colspan="7">Sin devoluciones ni garantías.</td></tr>';
        } catch (e) { msg(e.message, "error"); }
    }

    $(".form-posventa").addEventListener("submit", async e => {
        e.preventDefault();
        const cantidad = parsearCantidad($(".pv-cantidad").value);
        const motivo = $(".pv-motivo").value.trim();
        const tipo = $(".pv-tipo").value;
        if (cantidad === null || cantidad < 1) return msg("Escribe una cantidad válida.", "error");
        if (!motivo) return msg("Escribe el motivo.", "error");
        if (!confirm(`¿Registrar ${tipo === "DEVOLUCION" ? "la devolución" : "la garantía"} de ${cantidad} par(es) de la venta #${venta.id}?`)) return;
        const boton = $(".form-posventa button");
        boton.disabled = true;
        try {
            const r = await apiFetch(`/ventas/${venta.id}/posventa`, { method: "POST", body: JSON.stringify({
                lineaId: Number($(".pv-linea").value), tipo, cantidad, ubicacionId: Number($(".pv-ubicacion").value), motivo }) });
            $(".pv-cantidad").value = ""; $(".pv-motivo").value = "";
            msg(tipo === "DEVOLUCION" ? `Devolución registrada. Devuelve ${dinero(r.montoDevuelto)} al cliente.`
                : "Garantía registrada. Entrega el par de reemplazo.", "ok");
            cargar();
        } catch (err) { msg(err instanceof TypeError ? "No se pudo conectar con el servidor." : err.message, "error"); }
        finally { boton.disabled = false; }
    });
    cargar();
}
