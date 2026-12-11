// Devoluciones y garantías (página propia; antes se registraban dentro del detalle de Historial de ventas).
// Solo Dueño y Administrador. Usa js/formato.js (miles, leerEntero, restringirADigitos, textoVariante).
//
// Flujo: 1) se elige la venta (por número o de la lista)  2) se elige el producto, el tipo y la cantidad.
//   DEVOLUCIÓN: los pares vuelven al inventario de la ubicación elegida.
//   GARANTÍA:   sale del inventario un par igual de reemplazo; el defectuoso no vuelve a venta.
// Esta pantalla no maneja dinero: no pide ni muestra montos de devolución.
//
// API:
//   GET  /api/ventas?desde=&hasta=&ubicacionId=&pagina=&tamano=   → lista de ventas
//   GET  /api/ventas/{id}            → { id, fecha, pares, lineas: [{ lineaId, marca, modelo, referencia, color, talla,
//                                        calidad, ubicacionId, ubicacion, cantidad }] }
//   GET  /api/ventas/{id}/posventa   → [{ tipo, lineaId, producto, ubicacion, cantidad, motivo, usuario, fecha }]
//   POST /api/ventas/{id}/posventa   { lineaId, tipo: DEVOLUCION|GARANTIA, cantidad, ubicacionId, motivo }
(() => {
    // ===== PERMISOS =====
    const ROLES = ["DUENO", "ADMIN"];
    if (!requerirRol(...ROLES)) {
        document.querySelector(".dashboard").hidden = true;
        return;
    }

    const TAMANO_PAGINA = 20;

    // ===== ELEMENTOS DEL HTML =====
    const porId = id => document.getElementById(id);
    const formBuscar = porId("buscarForm");
    const inputNumero = porId("numeroVenta");
    const filtroDesde = porId("filtroDesde");
    const filtroHasta = porId("filtroHasta");
    const filtroUbicacion = porId("filtroUbicacion");
    const lista = porId("listaVentas");
    const mensajeBusqueda = porId("mensajeBusqueda");
    const textoVacio = porId("vacio");
    const contador = porId("contador");
    const botonVerMas = porId("verMasBtn");

    const panelVenta = porId("panelVenta");
    const tituloVenta = porId("tituloVenta");
    const resumenVenta = porId("resumenVenta");
    const tbodyLineas = document.querySelector("#tablaLineas tbody");
    const formPosventa = porId("posventaForm");
    const selLinea = porId("linea");
    const selTipo = porId("tipo");
    const inputCantidad = porId("cantidad");
    const selUbicacion = porId("ubicacion");
    const inputMotivo = porId("motivo");
    const ayudaTipo = porId("ayudaTipo");
    const mensaje = porId("mensaje");
    const botonRegistrar = porId("registrarBtn");
    const tbodyPosventa = document.querySelector("#tablaPosventa tbody");

    let ubicaciones = [];
    let ventas = [];
    let pagina = 0;
    let hayMas = false;
    let numeroBusqueda = 0;   // ignora respuestas viejas de la lista
    let numeroCarga = 0;      // ignora respuestas viejas al abrir una venta
    let ventaActual = null;   // detalle de la venta elegida
    let posventas = [];       // devoluciones y garantías ya registradas de esa venta

    const sesion = obtenerUsuarioSesion();
    const ubicacionFija = sesion?.rol !== "DUENO" ? sesion?.ubicacionId : null; // quien no es Dueño ve las ventas de la suya

    // ===== UTILIDADES =====
    const aISO = d => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
    const textoError = e => e instanceof TypeError ? "No se pudo conectar con el servidor." : e.message;
    const escapar = t => { const d = document.createElement("div"); d.textContent = t ?? ""; return d.innerHTML.replace(/"/g, "&quot;"); };
    const hora = iso => new Date(iso).toLocaleTimeString("es-CO", { hour: "numeric", minute: "2-digit" });
    const fechaHora = iso => new Date(iso).toLocaleString("es-CO", { dateStyle: "medium", timeStyle: "short" });
    const pares = n => `${miles(n)} ${n === 1 ? "par" : "pares"}`;
    const nombreTipo = t => t === "DEVOLUCION" ? "Devolución" : "Garantía";

    function escribir(elemento, texto, tipo) {
        elemento.textContent = texto;
        elemento.className = "mensaje " + (tipo || "");
    }

    function etiquetaDia(iso) {
        const dia = aISO(new Date(iso));
        const hoy = new Date();
        const ayer = new Date(); ayer.setDate(hoy.getDate() - 1);
        if (dia === aISO(hoy)) return "Hoy";
        if (dia === aISO(ayer)) return "Ayer";
        return new Date(iso).toLocaleDateString("es-CO", { weekday: "long", day: "numeric", month: "long" });
    }

    // ===== ACCESO A DATOS =====
    const apiUbicaciones = () => apiFetch("/ubicaciones");
    const apiVentas = p => apiFetch(`/ventas?${new URLSearchParams(p)}`)
        .then(l => l.map(v => ({ ...v, ubicaciones: [...new Set((v.lineas ?? []).map(x => x.ubicacion))] })));
    const apiVenta = id => apiFetch(`/ventas/${id}`);
    const apiPosventas = id => apiFetch(`/ventas/${id}/posventa`);
    const apiRegistrar = (id, datos) => apiFetch(`/ventas/${id}/posventa`, { method: "POST", body: JSON.stringify(datos) });

    // ===== 1. ELEGIR LA VENTA =====
    function llenarFiltroUbicaciones() {
        const opciones = ubicaciones.map(u => `<option value="${escapar(String(u.id))}">${escapar(u.nombre)}</option>`).join("");
        filtroUbicacion.innerHTML = (ubicacionFija ? "" : `<option value="">Todas las ubicaciones</option>`) + opciones;
        if (ubicacionFija) {
            filtroUbicacion.value = String(ubicacionFija);
            filtroUbicacion.disabled = true;
        }
    }

    function dibujarLista() {
        let diaActual = "";
        lista.innerHTML = ventas.map(v => {
            const clave = aISO(new Date(v.fecha));
            const titulo = clave !== diaActual ? `<h3 class="dia-titulo">${escapar(etiquetaDia(v.fecha))}</h3>` : "";
            diaActual = clave;
            const donde = (v.ubicaciones ?? []).join(", ");
            const elegida = ventaActual && ventaActual.id === v.id;
            return `${titulo}<div class="movimiento${elegida ? " elegida" : ""}">
                <button type="button" class="movimiento-fila" data-id="${escapar(String(v.id))}" aria-pressed="${elegida}">
                    <span class="movimiento-icono"><i class="fa-solid fa-receipt"></i></span>
                    <span class="movimiento-info">
                        <strong>Venta #${escapar(String(v.id))}</strong>
                        <small>${escapar(hora(v.fecha))}${donde ? " · " + escapar(donde) : ""}</small>
                    </span>
                    <strong class="movimiento-total">${escapar(pares(v.pares))}</strong>
                </button>
            </div>`;
        }).join("");
        contador.textContent = ventas.length;
        textoVacio.hidden = ventas.length > 0;
        botonVerMas.hidden = !hayMas;
    }

    async function buscarVentas(masPaginas = false) {
        if (filtroDesde.value && filtroHasta.value && filtroDesde.value > filtroHasta.value) {
            escribir(mensajeBusqueda, "La fecha inicial no puede ser posterior a la final.", "error");
            return;
        }
        escribir(mensajeBusqueda, "");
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
            escribir(mensajeBusqueda, textoError(error), "error");
        }
    }

    async function abrirVenta(id) {
        const mia = ++numeroCarga;
        escribir(mensajeBusqueda, "");
        try {
            const [venta, atendidas] = await Promise.all([apiVenta(id), apiPosventas(id)]);
            if (mia !== numeroCarga) return;
            ventaActual = venta;
            posventas = atendidas;
            escribir(mensaje, "");
            inputCantidad.value = "";
            inputMotivo.value = "";
            dibujarVenta();
            dibujarLista();
            panelVenta.hidden = false;
            panelVenta.scrollIntoView({ behavior: "smooth", block: "start" });
        } catch (error) {
            if (mia !== numeroCarga) return;
            escribir(mensajeBusqueda, textoError(error), "error");
        }
    }

    // ===== 2. LA VENTA ELEGIDA =====
    const atendidos = lineaId => posventas.filter(p => p.lineaId === lineaId).reduce((s, p) => s + p.cantidad, 0);
    const quedan = linea => linea.cantidad - atendidos(linea.lineaId);
    const lineaElegida = () => ventaActual?.lineas.find(l => String(l.lineaId) === selLinea.value);

    function dibujarVenta() {
        const v = ventaActual;
        tituloVenta.textContent = `2. Devolución o garantía · Venta #${v.id}`;
        resumenVenta.textContent = `${fechaHora(v.fecha)} · ${pares(v.pares)}`;

        tbodyLineas.innerHTML = v.lineas.map(l => `<tr class="${quedan(l) === 0 ? "agotada" : ""}">
            <td>${escapar(textoVariante(l))}<br><small>${escapar(l.referencia)}</small></td>
            <td>${escapar(l.ubicacion)}</td>
            <td>${escapar(miles(l.cantidad))}</td>
            <td>${escapar(miles(atendidos(l.lineaId)))}</td>
            <td><strong>${escapar(miles(quedan(l)))}</strong></td>
        </tr>`).join("");

        // Solo se ofrecen los productos que todavía tienen pares por atender
        const conCupo = v.lineas.filter(l => quedan(l) > 0);
        selLinea.innerHTML = conCupo.length
            ? conCupo.map(l => `<option value="${escapar(String(l.lineaId))}">${escapar(textoVariante(l))} (quedan ${quedan(l)})</option>`).join("")
            : `<option value="">Sin pares por atender</option>`;
        const sinCupo = conCupo.length === 0;
        for (const campo of [selLinea, selTipo, inputCantidad, selUbicacion, inputMotivo, botonRegistrar]) campo.disabled = sinCupo;
        if (sinCupo) escribir(mensaje, "Todos los pares de esta venta ya tuvieron devolución o garantía.", "");

        llenarUbicaciones();
        actualizarAyuda();

        tbodyPosventa.innerHTML = posventas.map(p => `<tr>
            <td>${escapar(fechaHora(p.fecha))}</td>
            <td>${escapar(nombreTipo(p.tipo))}</td>
            <td>${escapar(p.producto)}</td>
            <td>${escapar(miles(p.cantidad))}</td>
            <td>${escapar(p.ubicacion)}</td>
            <td>${escapar(p.motivo)}</td>
            <td>${escapar(p.usuario)}</td>
        </tr>`).join("") || `<tr><td colspan="7" class="vacio">Esta venta no tiene devoluciones ni garantías.</td></tr>`;
    }

    // La ubicación arranca en la de donde salió el producto; se puede cambiar (por ejemplo, devolver a otra bodega)
    function llenarUbicaciones() {
        const actual = selUbicacion.value;
        selUbicacion.innerHTML = ubicaciones.map(u => `<option value="${escapar(String(u.id))}">${escapar(u.nombre)}</option>`).join("");
        const l = lineaElegida();
        const deseada = l ? String(l.ubicacionId) : actual;
        if (ubicaciones.some(u => String(u.id) === deseada)) selUbicacion.value = deseada;
    }

    function actualizarAyuda() {
        ayudaTipo.textContent = selTipo.value === "DEVOLUCION"
            ? "Devolución: los pares vuelven al inventario de la ubicación elegida."
            : "Garantía: sale del inventario un par igual de reemplazo. El par defectuoso no vuelve a venta.";
    }

    selLinea.addEventListener("change", () => { llenarUbicaciones(); escribir(mensaje, ""); });
    selTipo.addEventListener("change", () => { actualizarAyuda(); escribir(mensaje, ""); });
    restringirADigitos(inputCantidad, () => escribir(mensaje, "Escribe solo números enteros, sin puntos ni comas.", "error"));

    formPosventa.addEventListener("submit", async evento => {
        evento.preventDefault();
        const linea = lineaElegida();
        const tipo = selTipo.value;
        const cantidad = leerEntero(inputCantidad);
        const motivo = inputMotivo.value.trim();

        if (!linea) return escribir(mensaje, "Elige el producto.", "error");
        if (!Number.isInteger(cantidad) || cantidad < 1) {
            inputCantidad.focus();
            return escribir(mensaje, "La cantidad debe ser un número entero mayor que 0, sin puntos ni comas.", "error");
        }
        const maximo = quedan(linea);
        if (cantidad > maximo) {
            inputCantidad.focus();
            return escribir(mensaje, `De ${textoVariante(linea)} solo quedan ${pares(maximo)} por devolver o cambiar.`, "error");
        }
        if (!selUbicacion.value) return escribir(mensaje, "Elige la ubicación.", "error");
        if (!motivo) {
            inputMotivo.focus();
            return escribir(mensaje, "Escribe el motivo.", "error");
        }

        const ubicacion = selUbicacion.selectedOptions[0].textContent;
        const pregunta = tipo === "DEVOLUCION"
            ? `Vas a registrar la devolución de ${pares(cantidad)} de ${textoVariante(linea)} (venta #${ventaActual.id}).\nLos pares volverán al inventario de ${ubicacion}. ¿Confirmas?`
            : `Vas a registrar la garantía de ${pares(cantidad)} de ${textoVariante(linea)} (venta #${ventaActual.id}).\nSaldrá del inventario de ${ubicacion} un par igual por cada par. ¿Confirmas?`;
        if (!confirm(pregunta)) return;

        botonRegistrar.disabled = true; // evita doble clic
        const idVenta = ventaActual.id;
        try {
            await apiRegistrar(idVenta, { lineaId: linea.lineaId, tipo, cantidad, ubicacionId: Number(selUbicacion.value), motivo });
            posventas = await apiPosventas(idVenta);
            inputCantidad.value = "";
            inputMotivo.value = "";
            dibujarVenta();
            escribir(mensaje, tipo === "DEVOLUCION"
                ? `Devolución registrada: ${pares(cantidad)} volvieron al inventario de ${ubicacion}.`
                : `Garantía registrada: entrega ${pares(cantidad)} de reemplazo (salieron del inventario de ${ubicacion}).`, "ok");
        } catch (error) {
            escribir(mensaje, textoError(error), "error");
            botonRegistrar.disabled = false;
        }
    });

    // ===== EVENTOS DE LA BÚSQUEDA =====
    restringirADigitos(inputNumero, () => escribir(mensajeBusqueda, "El número de venta solo lleva dígitos.", "error"));

    formBuscar.addEventListener("submit", evento => {
        evento.preventDefault();
        const id = leerEntero(inputNumero);
        if (!Number.isInteger(id) || id < 1) {
            inputNumero.focus();
            return escribir(mensajeBusqueda, "Escribe el número de la venta (solo dígitos).", "error");
        }
        abrirVenta(id);
    });

    lista.addEventListener("click", evento => {
        const fila = evento.target.closest(".movimiento-fila");
        if (fila) abrirVenta(Number(fila.dataset.id));
    });

    for (const campo of [filtroDesde, filtroHasta, filtroUbicacion]) campo.addEventListener("change", () => buscarVentas());
    botonVerMas.addEventListener("click", () => buscarVentas(true));

    // ===== CARGA INICIAL =====
    document.addEventListener("DOMContentLoaded", async () => {
        const hoy = new Date();
        const haceUnaSemana = new Date(); haceUnaSemana.setDate(hoy.getDate() - 6);
        filtroDesde.value = aISO(haceUnaSemana);
        filtroHasta.value = filtroDesde.max = filtroHasta.max = aISO(hoy);

        try {
            ubicaciones = (await apiUbicaciones()).filter(u => u.activa !== false);
        } catch (error) {
            escribir(mensajeBusqueda, textoError(error), "error");
        }
        llenarFiltroUbicaciones();
        buscarVentas();

        // Desde el Historial: devoluciones.html?venta=125
        const id = Number(new URLSearchParams(location.search).get("venta"));
        if (Number.isInteger(id) && id > 0) abrirVenta(id);
    });
})();