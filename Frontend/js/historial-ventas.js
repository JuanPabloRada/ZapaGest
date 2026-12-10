// Ventas realizadas: lista tipo "movimientos" con el detalle al tocar cada venta. (El cierre de caja está en cierre-caja.html.)
// Usa js/formato.js (miles, textoVariante).
(() => {
    // ===== PERMISOS =====
    // Decisión pendiente del PO: quién ve las ventas. Ajústalo aquí. (La venta no guarda vendedor ni cliente.)
    const ROLES_VER = ["DUENO", "ADMIN"];
    if (!requerirRol(...ROLES_VER)) {
        document.querySelector(".dashboard").hidden = true;
        return;
    }

    // MOCK: pasa a true cuando existan los endpoints de abajo
    const USAR_API_HISTORIAL = true;
    const TAMANO_PAGINA = 20;

    // ===== ELEMENTOS DEL HTML =====
    const porId = id => document.getElementById(id);
    const filtroDesde = porId("filtroDesde");
    const filtroHasta = porId("filtroHasta");
    const filtroUbicacion = porId("filtroUbicacion");
    const lista = porId("listaVentas");
    const mensaje = porId("mensaje");
    const textoVacio = porId("vacio");
    const contador = porId("contador");
    const botonVerMas = porId("verMasBtn");

    let ubicaciones = [];
    let ventas = [];          // las que se muestran (se acumulan al pedir más páginas)
    let pagina = 0;
    let hayMas = false;
    let numeroBusqueda = 0;   // ignora respuestas viejas
    const detalles = new Map(); // id → detalle ya pedido

    const sesion = obtenerUsuarioSesion();
    const ubicacionFija = sesion?.rol !== "DUENO" ? sesion?.ubicacionId : null; // quien no es Dueño ve solo la suya

    // ===== ACCESO A DATOS =====
    // GET /api/ventas?desde=YYYY-MM-DD&hasta=YYYY-MM-DD&ubicacionId=&pagina=0&tamano=20
    //     → [{ id, fecha, total, pares, metodoPago, ubicaciones: ["Bodega 1", ...] }]   (más nuevas primero)
    // GET /api/ventas/{id}
    //     → { id, fecha, total, pares, metodoPago, lineas: [{ marca, modelo, referencia, color, talla, calidad,
    //                                              ubicacion, cantidad, precioUnitario }] }
    // Todo sin vendedor, sin cliente y sin costos. El backend debe limitar a la ubicación del usuario si no es Dueño.
    const apiUbicaciones = () => USAR_API_HISTORIAL ? apiFetch("/ubicaciones") : Promise.resolve(MOCK.ubicaciones);
    const apiVentas = p => USAR_API_HISTORIAL
        ? apiFetch(`/ventas?${new URLSearchParams(p)}`).then(l => l.map(v => ({ ...v, ubicaciones: [...new Set((v.lineas ?? []).map(x => x.ubicacion))] })))
        : Promise.resolve(MOCK.listar(p));
    const apiVenta = id => USAR_API_HISTORIAL ? apiFetch(`/ventas/${id}`) : Promise.resolve(MOCK.detalle(id));

    // ===== UTILIDADES =====
    const METODOS = { EFECTIVO: "Efectivo", TRANSFERENCIA: "Transferencia", TARJETA: "Tarjeta" };
    const metodo = m => METODOS[m] ?? m ?? "";
    const dinero = n => "$" + miles(n);
    const aISO = d => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
    const textoError = e => e instanceof TypeError ? "No se pudo conectar con el servidor." : e.message;
    const escapar = t => { const d = document.createElement("div"); d.textContent = t ?? ""; return d.innerHTML; };
    const hora = iso => new Date(iso).toLocaleTimeString("es-CO", { hour: "numeric", minute: "2-digit" });

    function etiquetaDia(iso) {
        const dia = aISO(new Date(iso));
        const hoy = new Date();
        const ayer = new Date(); ayer.setDate(hoy.getDate() - 1);
        if (dia === aISO(hoy)) return "Hoy";
        if (dia === aISO(ayer)) return "Ayer";
        return new Date(iso).toLocaleDateString("es-CO", { weekday: "long", day: "numeric", month: "long" });
    }

    function llenarUbicaciones(select) {
        const opciones = ubicaciones.map(u => `<option value="${escapar(String(u.id))}">${escapar(u.nombre)}</option>`).join("");
        select.innerHTML = (ubicacionFija ? "" : `<option value="">Todas las ubicaciones</option>`) + opciones;
        if (ubicacionFija) {
            select.value = String(ubicacionFija);
            select.disabled = true; // la ubicación del usuario no se cambia aquí
        }
    }

    // ===== LISTA DE VENTAS =====
    function dibujarLista() {
        let diaActual = "";
        lista.innerHTML = ventas.map(v => {
            const clave = aISO(new Date(v.fecha));
            const titulo = clave !== diaActual ? `<h3 class="dia-titulo">${escapar(etiquetaDia(v.fecha))}</h3>` : "";
            diaActual = clave;
            const donde = (v.ubicaciones ?? []).join(", ");
            return `${titulo}<div class="movimiento">
                <button type="button" class="movimiento-fila" data-id="${escapar(String(v.id))}" aria-expanded="false">
                    <span class="movimiento-icono"><i class="fa-solid fa-receipt"></i></span>
                    <span class="movimiento-info">
                        <strong>Venta #${escapar(String(v.id))}</strong>
                        <small>${escapar(hora(v.fecha))} · ${escapar(miles(v.pares))} ${v.pares === 1 ? "par" : "pares"} · ${v.metodoPago ? escapar(metodo(v.metodoPago)) : ""}${donde ? (v.metodoPago ? " · " : "") + escapar(donde) : ""}</small>
                    </span>
                    <strong class="movimiento-total">${dinero(v.total)}</strong>
                </button>
                <div class="movimiento-detalle" hidden></div>
            </div>`;
        }).join("");
        contador.textContent = ventas.length;
        textoVacio.hidden = ventas.length > 0;
        botonVerMas.hidden = !hayMas;
    }

    function detalleHtml(d) {
        const filas = d.lineas.map(l => {
            const subtotal = l.cantidad * l.precioUnitario;
            return `<tr>
                <td>${escapar(textoVariante(l))}<br><small>${escapar(l.referencia)}</small></td>
                <td>${escapar(l.ubicacion)}</td>
                <td>${escapar(miles(l.cantidad))}</td>
                <td>${dinero(l.precioUnitario)}</td>
                <td>${dinero(subtotal)}</td>
            </tr>`;
        }).join("");
        return `<table>
            <thead><tr><th>Producto</th><th>Sale de</th><th>Cant.</th><th>Precio</th><th>Subtotal</th></tr></thead>
            <tbody>${filas}</tbody></table>
            <p class="total-detalle"><strong>Total ${dinero(d.total)}</strong> · ${escapar(miles(d.pares))} ${d.pares === 1 ? "par" : "pares"} ${d.metodoPago ? "· Pago: " + escapar(metodo(d.metodoPago)) : ""}</p>
            <div class="posventa"></div>`;
    }

    lista.addEventListener("click", async evento => {
        const fila = evento.target.closest(".movimiento-fila");
        if (!fila) return;
        const caja = fila.nextElementSibling;
        const abrir = caja.hidden;

        caja.hidden = !abrir;
        fila.setAttribute("aria-expanded", String(abrir));
        if (!abrir || caja.dataset.listo) return;

        caja.textContent = "Cargando...";
        try {
            const id = fila.dataset.id;
            if (!detalles.has(id)) detalles.set(id, await apiVenta(id));
            caja.innerHTML = detalleHtml(detalles.get(id));
            if (USAR_API_HISTORIAL && window.montarPosventa) montarPosventa(caja.querySelector(".posventa"), detalles.get(id), ubicaciones);
            caja.dataset.listo = "1";
        } catch (error) {
            caja.textContent = textoError(error);
        }
    });

    async function buscar(masPaginas = false) {
        if (filtroDesde.value && filtroHasta.value && filtroDesde.value > filtroHasta.value) {
            mensaje.textContent = "La fecha inicial no puede ser posterior a la final.";
            mensaje.className = "mensaje error";
            return;
        }
        mensaje.textContent = "";
        pagina = masPaginas ? pagina + 1 : 0;
        const mia = ++numeroBusqueda;

        const parametros = { pagina, tamano: TAMANO_PAGINA };
        if (filtroDesde.value) parametros.desde = filtroDesde.value;
        if (filtroHasta.value) parametros.hasta = filtroHasta.value;
        if (filtroUbicacion.value) parametros.ubicacionId = filtroUbicacion.value;

        try {
            const resultado = await apiVentas(parametros);
            if (mia !== numeroBusqueda) return;
            ventas = masPaginas ? ventas.concat(resultado) : resultado;
            hayMas = resultado.length >= TAMANO_PAGINA;
            dibujarLista();
        } catch (error) {
            if (mia !== numeroBusqueda) return;
            mensaje.textContent = textoError(error);
            mensaje.className = "mensaje error";
        }
    }

    // ===== EVENTOS =====
    for (const campo of [filtroDesde, filtroHasta, filtroUbicacion]) campo.addEventListener("change", () => buscar());
    botonVerMas.addEventListener("click", () => buscar(true));

    document.addEventListener("DOMContentLoaded", async () => {
        const hoy = new Date();
        const haceUnaSemana = new Date(); haceUnaSemana.setDate(hoy.getDate() - 6);
        filtroDesde.value = aISO(haceUnaSemana);
        filtroHasta.value = filtroDesde.max = filtroHasta.max = aISO(hoy);

        try {
            ubicaciones = (await apiUbicaciones()).filter(u => u.activa !== false);
        } catch (error) {
            mensaje.textContent = textoError(error);
            mensaje.className = "mensaje error";
        }
        llenarUbicaciones(filtroUbicacion);

        buscar();
    });

    // ===== DATOS DE EJEMPLO (solo mientras USAR_API_HISTORIAL sea false) =====
    const MOCK = (() => {
        const ubic = [{ id: 1, nombre: "Bodega 1" }, { id: 2, nombre: "Local Centro" }, { id: 3, nombre: "Local Norte" }];
        const nombre = id => ubic.find(u => u.id === id).nombre;
        const fechaDe = (dias, h, m) => { const d = new Date(); d.setDate(d.getDate() - dias); d.setHours(h, m, 0, 0); return d.toISOString(); };
        const linea = (ubicacionId, modelo, referencia, color, talla, calidad, cantidad, precioUnitario) =>
            ({ marca: "Nike", modelo, referencia, color, talla, calidad, ubicacionId, ubicacion: nombre(ubicacionId), cantidad, precioUnitario });

        const base = [
            { id: 6, fecha: fechaDe(0, 15, 40), lineas: [linea(2, "Air Force 1", "AF1-001", "Blanco", "40", "AAA", 2, 120000)] },
            { id: 5, fecha: fechaDe(0, 10, 5), lineas: [linea(2, "Air Force 1", "AF1-001", "Negro", "38", "AAA", 1, 125000), linea(3, "Dunk Low", "DK-003", "Gris", "41", "AA", 2, 95000)] },
            { id: 4, fecha: fechaDe(1, 17, 20), lineas: [linea(1, "Air Max 90", "AM9-010", "Blanco", "42", "AAA", 3, 140000)] },
            { id: 3, fecha: fechaDe(2, 11, 15), lineas: [linea(3, "Dunk Low", "DK-003", "Gris", "39", "AA", 1, 98000)] },
            { id: 2, fecha: fechaDe(4, 9, 30), lineas: [linea(2, "Air Force 1", "AF1-001", "Blanco", "37", "AAA", 4, 118000)] },
            { id: 1, fecha: fechaDe(9, 14, 0), lineas: [linea(1, "Air Max 90", "AM9-010", "Negro", "43", "AAA", 2, 142000)] },
        ];
        const metodos = { 6: "EFECTIVO", 5: "TRANSFERENCIA", 4: "TARJETA", 3: "EFECTIVO", 2: "TRANSFERENCIA", 1: "EFECTIVO" };
        base.forEach(v => { v.metodoPago = metodos[v.id]; });
        const pares = v => v.lineas.reduce((s, l) => s + l.cantidad, 0);
        const total = v => v.lineas.reduce((s, l) => s + l.cantidad * l.precioUnitario, 0);
        const enRango = (v, p) => {
            const dia = aISO(new Date(v.fecha));
            return (!p.desde || dia >= p.desde) && (!p.hasta || dia <= p.hasta) &&
                (!p.ubicacionId || v.lineas.some(l => String(l.ubicacionId) === String(p.ubicacionId)));
        };
        return {
            ubicaciones: ubic,
            listar: p => base.filter(v => enRango(v, p)).slice(p.pagina * TAMANO_PAGINA, (p.pagina + 1) * TAMANO_PAGINA).map(v => ({
                id: v.id, fecha: v.fecha, total: total(v), pares: pares(v), metodoPago: v.metodoPago, ubicaciones: [...new Set(v.lineas.map(l => l.ubicacion))],
            })),
            detalle: id => { const v = base.find(x => String(x.id) === String(id)); return { id: v.id, fecha: v.fecha, total: total(v), pares: pares(v), metodoPago: v.metodoPago, lineas: v.lineas }; },
        };
    })();
})();