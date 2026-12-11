// Corrección de inventario. API: POST /inventario/ajustes { varianteId, ubicacionId, cantidadNueva, motivo }
//                              GET  /inventario/ajustes (últimas 100) · GET /inventario/existencias?ubicacionId=
(() => {
    const usuario = obtenerUsuarioSesion();
    if (!usuario || !["DUENO", "ADMIN"].includes(usuario.rol)) return;

    const $ = id => document.getElementById(id);
    let existencias = [];
    const textoError = e => e instanceof TypeError ? "No se pudo conectar con el servidor." : e.message;
    const escapar = t => { const d = document.createElement("div"); d.textContent = t ?? ""; return d.innerHTML.replace(/"/g, "&quot;"); };
    const escribir = (el, texto, tipo) => { el.textContent = texto; el.className = "mensaje " + (tipo || ""); };
    const producto = v => `${v.marca ? v.marca + " " : ""}${v.modelo} · ${v.color} · ${v.talla} · ${v.calidad}`;

    async function cargarExistencias() {
        const id = $("ajUbicacion").value;
        existencias = [];
        $("ajVariante").innerHTML = '<option value="">Elige primero la ubicación</option>';
        if (!id) return;
        try {
            existencias = await apiFetch(`/inventario/existencias?ubicacionId=${encodeURIComponent(id)}`);
            $("ajVariante").innerHTML = '<option value="">Elige el producto</option>' + existencias.map(v =>
                `<option value="${v.varianteId}">${escapar(producto(v))} (${escapar(v.referencia)}) · hay ${miles(v.cantidad)}</option>`).join("");
        } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
    }

    async function cargarAjustes() {
        try {
            const lista = await apiFetch("/inventario/ajustes");
            $("tablaAjustes").querySelector("tbody").innerHTML = lista.map(a =>
                `<tr><td>${new Date(a.fecha).toLocaleString("es-CO", { dateStyle: "short", timeStyle: "short" })}</td>
                 <td>${a.tipo === "RECLASIFICACION" ? "Producto" : "Cantidad"}</td>
                 <td>${escapar(producto(a))}${a.destino ? "<br><small>→ " + escapar(a.destino) + "</small>" : ""}</td>
                 <td>${escapar(a.ubicacion)}</td><td>${miles(a.cantidadAnterior)}</td>
                 <td>${miles(a.cantidadNueva)}</td><td>${escapar(a.motivo)}</td><td>${escapar(a.usuario)}</td></tr>`
            ).join("") || '<tr><td colspan="8">Aún no hay correcciones.</td></tr>';
        } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
    }

    // ===== Corrección de referencia / color / talla / calidad =====
    const opcs = (sel, lista, ini) => { sel.innerHTML = `<option value="">${ini}</option>` +
        lista.map(o => `<option value="${escapar(String(o.id))}">${escapar(o.nombre)}</option>`).join(""); };
    let modelos = null;

    async function cambiarTipo() {
        const recl = $("ajTipo").value === "RECLASIFICACION";
        $("ajDestino").hidden = !recl;
        $("ajCantidadLabel").textContent = recl ? "¿Cuántos pares están mal registrados?" : "Cantidad real (pares)";
        if (recl && !modelos) {
            try {
                modelos = (await apiFetch("/catalogo")).filter(m => m.activa !== false);
                opcs($("ajReferencia"), modelos.map(m => ({ id: m.id, nombre: `${m.marca ? m.marca + " " : ""}${m.nombre} (${m.referencia})` })), "Elige la referencia");
            } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
        }
    }

    async function cambiarReferencia() {
        for (const id of ["ajColor", "ajTalla", "ajCalidad"]) opcs($(id), [], "Elige primero la referencia");
        if (!$("ajReferencia").value) return;
        try {
            const o = await apiFetch(`/catalogo/${encodeURIComponent($("ajReferencia").value)}/opciones`);
            opcs($("ajColor"), o.colores, "Elige el color");
            opcs($("ajTalla"), o.tallas, "Elige la talla");
            opcs($("ajCalidad"), o.calidades, "Elige la calidad");
        } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
    }

    async function reclasificar() {
        const varianteId = $("ajVariante").value;
        const cantidad = parsearCantidad($("ajCantidad").value);
        const motivo = $("ajMotivo").value.trim();
        const ids = ["ajReferencia", "ajColor", "ajTalla", "ajCalidad"].map(id => $(id).value);
        if (!$("ajUbicacion").value) return escribir($("mensajeAjuste"), "Elige la ubicación.", "error");
        if (!varianteId) return escribir($("mensajeAjuste"), "Elige el producto mal registrado.", "error");
        const v = existencias.find(x => String(x.varianteId) === varianteId);
        if (cantidad === null || cantidad < 1 || cantidad > v.cantidad) return escribir($("mensajeAjuste"), `Escribe cuántos pares están mal (1 a ${miles(v.cantidad)}).`, "error");
        if (ids.some(x => !x)) return escribir($("mensajeAjuste"), "Elige la referencia, el color, la talla y la calidad correctos.", "error");
        if (!motivo) return escribir($("mensajeAjuste"), "Escribe el motivo de la corrección.", "error");
        const correcto = ["ajReferencia", "ajColor", "ajTalla", "ajCalidad"].map(id => $(id).selectedOptions[0].text).join(" · ");
        if (!confirm(`Antes: ${miles(cantidad)} pares registrados como ${producto(v)}.\nDespués: ${correcto}.\n¿Guardar la corrección?`)) return;
        $("ajBtn").disabled = true;
        try {
            const [referenciaId, colorId, tallaId, calidadId] = ids.map(Number);
            await apiFetch("/inventario/ajustes/reclasificar", { method: "POST", body: JSON.stringify({
                varianteId: Number(varianteId), ubicacionId: Number($("ajUbicacion").value), cantidad,
                referenciaId, colorId, tallaId, calidadId, motivo }) });
            $("ajCantidad").value = "";
            $("ajMotivo").value = "";
            escribir($("mensajeAjuste"), "Corrección guardada: los pares quedaron en el producto correcto.", "ok");
            await Promise.all([cargarExistencias(), cargarAjustes()]);
        } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
        finally { $("ajBtn").disabled = false; }
    }

    async function guardar(event) {
        event.preventDefault();
        if ($("ajTipo").value === "RECLASIFICACION") return reclasificar();
        const varianteId = $("ajVariante").value;
        const cantidad = parsearCantidad($("ajCantidad").value);
        const motivo = $("ajMotivo").value.trim();
        if (!$("ajUbicacion").value) return escribir($("mensajeAjuste"), "Elige la ubicación.", "error");
        if (!varianteId) return escribir($("mensajeAjuste"), "Elige el producto.", "error");
        if (cantidad === null || cantidad < 0 || cantidad > 100000) return escribir($("mensajeAjuste"), "Escribe la cantidad real (0 a 100.000).", "error");
        if (!motivo) return escribir($("mensajeAjuste"), "Escribe el motivo de la corrección.", "error");
        const v = existencias.find(x => String(x.varianteId) === varianteId);
        if (!confirm(`¿Cambiar ${producto(v)} de ${miles(v.cantidad)} a ${miles(cantidad)} pares?`)) return;
        $("ajBtn").disabled = true;
        try {
            await apiFetch("/inventario/ajustes", { method: "POST", body: JSON.stringify({
                varianteId: Number(varianteId), ubicacionId: Number($("ajUbicacion").value), cantidadNueva: cantidad, motivo }) });
            $("ajCantidad").value = "";
            $("ajMotivo").value = "";
            escribir($("mensajeAjuste"), "Corrección guardada.", "ok");
            await Promise.all([cargarExistencias(), cargarAjustes()]);
        } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
        finally { $("ajBtn").disabled = false; }
    }

    document.addEventListener("DOMContentLoaded", async () => {
        $("panelAjuste").hidden = false;
        try {
            const ubic = (await apiFetch("/ubicaciones")).filter(u => u.activa !== false);
            $("ajUbicacion").innerHTML = '<option value="">Elige la ubicación</option>' +
                ubic.map(u => `<option value="${u.id}">${escapar(u.nombre)}</option>`).join("");
        } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
        $("ajUbicacion").addEventListener("change", cargarExistencias);
        $("ajusteForm").addEventListener("submit", guardar);
        $("ajTipo").addEventListener("change", cambiarTipo);
        $("ajReferencia").addEventListener("change", cambiarReferencia);
        cargarAjustes();
    });
})();
