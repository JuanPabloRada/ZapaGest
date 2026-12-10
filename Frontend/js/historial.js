// Historial de ventas, cierre de caja, y devoluciones/garantías. Solo Dueño y Administrador.
// API: GET /ventas?desde&hasta&ubicacionId&pagina&tamano · GET /ventas/{id} · GET /ventas/cierre?fecha&ubicacionId
//      GET y POST /ventas/{id}/posventa
(() => {
    const usuario = obtenerUsuarioSesion();
    if (!usuario || !["DUENO", "ADMIN"].includes(usuario.rol)) return;

    const $ = id => document.getElementById(id);
    const TAMANO = 20;
    let pagina = 0;
    let ventaActual = null;
    let ubicaciones = [];

    const dinero = n => "$" + Number(n ?? 0).toLocaleString("es-CO");
    const fechaHora = iso => new Date(iso).toLocaleString("es-CO", { dateStyle: "short", timeStyle: "short" });
    const hoy = () => new Date().toLocaleDateString("en-CA", { timeZone: "America/Bogota" });
    const textoError = e => e instanceof TypeError ? "No se pudo conectar con el servidor." : e.message;
    const escapar = t => { const d = document.createElement("div"); d.textContent = t ?? ""; return d.innerHTML.replace(/"/g, "&quot;"); };
    const escribir = (el, texto, tipo) => { el.textContent = texto; el.className = "mensaje " + (tipo || ""); };
    const producto = l => `${l.marca} ${l.modelo} · ${l.color} · ${l.talla} · ${l.calidad}`;
    const opcionesUbicacion = conTodas => (conTodas ? '<option value="">Todas</option>' : "") +
        ubicaciones.map(u => `<option value="${u.id}">${escapar(u.nombre)}</option>`).join("");

    // ===== CIERRE =====
    async function verCierre() {
        const p = new URLSearchParams();
        if ($("cierreFecha").value) p.set("fecha", $("cierreFecha").value);
        if ($("cierreUbicacion").value) p.set("ubicacionId", $("cierreUbicacion").value);
        escribir($("mensajeCierre"), "Cargando…");
        try {
            const c = await apiFetch(`/ventas/cierre?${p}`);
            $("tablaCierre").querySelector("tbody").innerHTML = c.ubicaciones.map(f =>
                `<tr><td>${escapar(f.ubicacion)}</td><td>${f.ventas}</td><td>${miles(f.pares ?? 0)}</td><td>${dinero(f.total)}</td></tr>`
            ).join("") || '<tr><td colspan="4">No hubo ventas ese día.</td></tr>';
            $("cierreResumen").textContent = `Ventas: ${c.ventas} · Pares: ${miles(c.pares)} · Total vendido: ${dinero(c.total)}`
                + ` · Devoluciones: ${dinero(c.devuelto)} · Neto en caja: ${dinero(c.neto)}`;
            escribir($("mensajeCierre"), "");
        } catch (e) { escribir($("mensajeCierre"), textoError(e), "error"); }
    }

    // ===== HISTORIAL =====
    async function buscar(nuevaPagina = 0) {
        const desde = $("histDesde").value, hasta = $("histHasta").value;
        if (desde && hasta && desde > hasta) return escribir($("mensajeHist"), "La fecha 'Desde' no puede ser después de 'Hasta'.", "error");
        const p = new URLSearchParams({ pagina: nuevaPagina, tamano: TAMANO });
        if (desde) p.set("desde", desde);
        if (hasta) p.set("hasta", hasta);
        if ($("histUbicacion").value) p.set("ubicacionId", $("histUbicacion").value);
        escribir($("mensajeHist"), "Cargando…");
        try {
            const lista = await apiFetch(`/ventas?${p}`);
            pagina = nuevaPagina;
            $("tablaHistorial").querySelector("tbody").innerHTML = lista.map(v =>
                `<tr><td>#${v.id}</td><td>${fechaHora(v.fecha)}</td><td>${miles(v.pares)}</td><td>${dinero(v.total)}</td>
                 <td><button type="button" class="btn-ver" data-id="${v.id}">Ver</button></td></tr>`).join("");
            $("histVacio").hidden = lista.length > 0;
            $("histPagina").textContent = `Página ${pagina + 1}`;
            $("histAnterior").disabled = pagina === 0;
            $("histSiguiente").disabled = lista.length < TAMANO;
            escribir($("mensajeHist"), "");
        } catch (e) { escribir($("mensajeHist"), textoError(e), "error"); }
    }

    // ===== DETALLE + POSVENTA =====
    async function verVenta(id) {
        try {
            const [venta, posventa] = await Promise.all([apiFetch(`/ventas/${id}`), apiFetch(`/ventas/${id}/posventa`)]);
            ventaActual = venta;
            $("panelDetalle").hidden = false;
            $("detalleTitulo").textContent = `Venta #${venta.id} · ${fechaHora(venta.fecha)} · ${dinero(venta.total)}`;
            $("tablaDetalle").querySelector("tbody").innerHTML = venta.lineas.map(l =>
                `<tr><td>${escapar(producto(l))}</td><td>${escapar(l.ubicacion)}</td><td>${l.cantidad}</td>
                 <td>${dinero(l.precioUnitario)}</td><td>${dinero(l.subtotal)}</td></tr>`).join("");
            $("pvLinea").innerHTML = venta.lineas.map(l =>
                `<option value="${l.lineaId}" data-ubicacion="${l.ubicacionId}">${escapar(producto(l))} (${l.cantidad})</option>`).join("");
            $("pvUbicacion").innerHTML = opcionesUbicacion(false);
            $("pvUbicacion").value = String(venta.lineas[0]?.ubicacionId ?? "");
            $("tablaPosventa").querySelector("tbody").innerHTML = posventa.map(p =>
                `<tr><td>${p.tipo === "DEVOLUCION" ? "Devolución" : "Garantía"}</td><td>${escapar(p.producto)}</td><td>${p.cantidad}</td>
                 <td>${escapar(p.ubicacion)}</td><td>${dinero(p.montoDevuelto)}</td><td>${escapar(p.motivo)}</td><td>${escapar(p.usuario)}</td></tr>`
            ).join("") || '<tr><td colspan="7">Sin devoluciones ni garantías.</td></tr>';
            escribir($("mensajePv"), "");
            $("panelDetalle").scrollIntoView({ behavior: "smooth" });
        } catch (e) { escribir($("mensajeHist"), textoError(e), "error"); }
    }

    async function registrarPosventa(event) {
        event.preventDefault();
        if (!ventaActual) return;
        const cantidad = parsearCantidad($("pvCantidad").value);
        const motivo = $("pvMotivo").value.trim();
        if (cantidad === null || cantidad < 1) return escribir($("mensajePv"), "Escribe una cantidad válida.", "error");
        if (!motivo) return escribir($("mensajePv"), "Escribe el motivo.", "error");
        const tipo = $("pvTipo").value;
        const texto = tipo === "DEVOLUCION" ? "la devolución" : "la garantía";
        if (!confirm(`¿Registrar ${texto} de ${cantidad} par(es) de la venta #${ventaActual.id}?`)) return;
        $("pvBtn").disabled = true;
        try {
            const r = await apiFetch(`/ventas/${ventaActual.id}/posventa`, {
                method: "POST",
                body: JSON.stringify({ lineaId: Number($("pvLinea").value), tipo, cantidad,
                    ubicacionId: Number($("pvUbicacion").value), motivo }),
            });
            $("pvCantidad").value = "";
            $("pvMotivo").value = "";
            await verVenta(ventaActual.id);
            escribir($("mensajePv"), tipo === "DEVOLUCION"
                ? `Devolución registrada. Devuelve ${dinero(r.montoDevuelto)} al cliente.`
                : "Garantía registrada. Entrega el par de reemplazo.", "ok");
        } catch (e) { escribir($("mensajePv"), textoError(e), "error"); }
        finally { $("pvBtn").disabled = false; }
    }

    document.addEventListener("DOMContentLoaded", async () => {
        ["panelCierre", "panelHistorial"].forEach(id => $(id).hidden = false);
        $("cierreFecha").value = hoy();
        try {
            ubicaciones = (await apiFetch("/ubicaciones")).filter(u => u.activa !== false);
        } catch { ubicaciones = []; }
        $("cierreUbicacion").innerHTML = opcionesUbicacion(true);
        $("histUbicacion").innerHTML = opcionesUbicacion(true);

        $("cierreBtn").addEventListener("click", verCierre);
        $("histBtn").addEventListener("click", () => buscar(0));
        $("histAnterior").addEventListener("click", () => buscar(pagina - 1));
        $("histSiguiente").addEventListener("click", () => buscar(pagina + 1));
        $("tablaHistorial").addEventListener("click", e => {
            const b = e.target.closest(".btn-ver");
            if (b) verVenta(b.dataset.id);
        });
        $("pvLinea").addEventListener("change", () => {
            $("pvUbicacion").value = $("pvLinea").selectedOptions[0]?.dataset.ubicacion ?? "";
        });
        $("posventaForm").addEventListener("submit", registrarPosventa);
        verCierre();
        buscar(0);
    });
})();
