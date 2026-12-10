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
                 <td>${escapar(producto(a))}</td><td>${escapar(a.ubicacion)}</td><td>${miles(a.cantidadAnterior)}</td>
                 <td>${miles(a.cantidadNueva)}</td><td>${escapar(a.motivo)}</td><td>${escapar(a.usuario)}</td></tr>`
            ).join("") || '<tr><td colspan="7">Aún no hay correcciones.</td></tr>';
        } catch (e) { escribir($("mensajeAjuste"), textoError(e), "error"); }
    }

    async function guardar(event) {
        event.preventDefault();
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
        cargarAjustes();
    });
})();
