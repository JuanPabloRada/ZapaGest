// El buscador lo usan todos los roles (HU-09 y HU-10): no pide requerirRol, solo sesión (menu-rol.js).

// ===== ELEMENTOS DEL HTML =====
const inputBusqueda = document.getElementById("q");
const filtroColor = document.getElementById("filtroColor");
const filtroTalla = document.getElementById("filtroTalla");
const filtroCalidad = document.getElementById("filtroCalidad");
const filtroUbicacion = document.getElementById("filtroUbicacion");
const estado = document.getElementById("estado");
const mensaje = document.getElementById("mensaje");
const tbody = document.querySelector("#tablaResultados tbody");

// El backend (ConsultaInventarioController) recibe color, talla y calidad como IDS (Long) y q como texto.
// También acepta pagina (desde 0), tamano (máximo 100) e incluirAgotados (por defecto false).
const FILTRAR_POR_ID = true;
const PARAMETROS = { q: "q", color: "color", talla: "talla", calidad: "calidad", ubicacion: "ubicacion" };
const TAMANO_PAGINA = 100; // por defecto el backend devuelve 50; pedimos el máximo

const ESPERA_MS = 300;
const MAX_FILAS = 100; // tope en pantalla; la búsqueda sirve para afinar
let temporizador = null;
let numeroBusqueda = 0; // para ignorar respuestas viejas

// ===== ACCESO A DATOS =====
// GET /api/inventario/buscar (los tres roles). Con incluirAgotados=true recorre todo el catálogo, hasta 100 por página.
// Respuesta (sin costos): [{ referencia, modelo, color, talla, calidad,
//   precioSugerido, total, ubicaciones: [{ ubicacion, cantidad }] }]
function buscarVariantes(filtros) {
    const parametros = new URLSearchParams();
    for (const [clave, valor] of Object.entries(filtros)) {
        if (valor) parametros.set(PARAMETROS[clave], valor);
    }
    // Siempre con agotados (decisión del PO): sale todo el catálogo, aunque tenga 0 pares o nunca haya tenido
    // un ingreso. Así se ve "Agotado" y no "no existe".
    parametros.set("incluirAgotados", "true");
    parametros.set("tamano", TAMANO_PAGINA);
    return apiFetch(`/inventario/buscar?${parametros}`);
}

// ===== UTILIDADES =====

function textoError(error) {
    return error instanceof TypeError ? "No se pudo conectar con el servidor." : error.message;
}

function escapar(texto) {
    const div = document.createElement("div");
    div.textContent = texto ?? "";
    return div.innerHTML.replace(/"/g, "&quot;");
}

function dinero(numero) {
    return "$" + Number(numero).toLocaleString("es-CO");
}

// opciones: [{ valor, texto }]
function llenarFiltro(select, opciones, textoInicial) {
    select.innerHTML = `<option value="">${textoInicial}</option>` +
        opciones.map(o => `<option value="${escapar(String(o.valor))}">${escapar(o.texto)}</option>`).join("");
}

// Convierte la lista de la API en opciones: el valor es el id o el nombre según FILTRAR_POR_ID
const aOpciones = lista => lista.map(x => ({ valor: FILTRAR_POR_ID ? x.id : x.nombre, texto: String(x.nombre) }));

// ===== RESULTADOS =====

function textoDisponibilidad(v) {
    if (v.total <= 0) return "<strong>Agotado</strong>";
    const conStock = v.ubicaciones.filter(u => u.cantidad > 0);
    // Desglose por ubicación: siempre con la cantidad de cada una
    const donde = conStock.map(u => `${escapar(u.ubicacion)}: ${u.cantidad}`).join(" · ");
    return `<strong>Sí hay ${v.total} ${v.total === 1 ? "par" : "pares"}</strong><br><small>${donde}</small>`;
}

// Se muestra primero el NOMBRE (marca + modelo) y después la referencia, cada uno en su columna.
function dibujarResultados(lista) {
    tbody.innerHTML = [...lista].sort((a, b) => (b.total > 0) - (a.total > 0)).slice(0, MAX_FILAS).map(v => `<tr class="${v.total <= 0 ? "agotado" : ""}">
        <td><strong>${escapar([v.marca, v.modelo].filter(Boolean).join(" "))}</strong></td>
        <td>${escapar(v.referencia)}</td>
        <td>${escapar(v.color)}</td>
        <td>${escapar(v.talla)}</td>
        <td>${escapar(v.calidad)}</td>
        <td class="disponibilidad">${textoDisponibilidad(v)}</td>
        <td>${v.precioSugerido == null ? "<small>Sin precio</small>" : dinero(v.precioSugerido)}</td>
    </tr>`).join("");
}

async function buscar() {
    const filtros = {
        q: inputBusqueda.value.trim(),
        color: filtroColor.value,
        talla: filtroTalla.value,
        calidad: filtroCalidad.value,
        ubicacion: filtroUbicacion.value,
    };
    const nombreUbicacion = filtros.ubicacion ? filtroUbicacion.selectedOptions[0]?.text : "";

    const hayCriterio = Boolean(filtros.q || filtros.color || filtros.talla || filtros.calidad || filtros.ubicacion);

    const mia = ++numeroBusqueda;
    const inicio = performance.now();
    estado.textContent = "Buscando...";
    mensaje.textContent = "";

    try {
        let lista = await buscarVariantes(filtros);
        if (mia !== numeroBusqueda) return; // llegó una respuesta más nueva
        // Con una ubicación elegida solo se muestra lo que tiene pares ahí (así funciona aunque el backend no filtre)
        if (nombreUbicacion) {
            lista = lista.filter(v => v.ubicaciones.some(u => u.ubicacion === nombreUbicacion && u.cantidad > 0));
        }
        dibujarResultados(lista);
        const ms = Math.round(performance.now() - inicio);
        if (lista.length === 0) {
            estado.textContent = hayCriterio
                ? `Sin resultados (${ms} ms). Revisa el nombre o quita algún filtro.`
                : "Aún no hay mercancía registrada. Se carga en Inventario.";
        } else {
            estado.textContent = `${lista.length} resultado${lista.length === 1 ? "" : "s"} en ${ms} ms` +
                (lista.length >= MAX_FILAS ? ` · puede haber más; usa la búsqueda o los filtros para afinar` : "");
        }
    } catch (error) {
        if (mia !== numeroBusqueda) return;
        estado.textContent = "";
        mensaje.textContent = textoError(error);
        mensaje.className = "mensaje error";
    }
}

function buscarConEspera() {
    clearTimeout(temporizador);
    temporizador = setTimeout(buscar, ESPERA_MS);
}

// ===== EVENTOS =====

inputBusqueda.addEventListener("input", buscarConEspera);
for (const filtro of [filtroColor, filtroTalla, filtroCalidad, filtroUbicacion]) {
    filtro.addEventListener("change", buscar);
}

document.addEventListener("DOMContentLoaded", async () => {
    llenarFiltro(filtroColor, [], "Todos los colores");
    llenarFiltro(filtroTalla, [], "Todas las tallas");
    llenarFiltro(filtroCalidad, [], "Todas las calidades");
    llenarFiltro(filtroUbicacion, [], "Todas las ubicaciones");

    // Permite llegar con la búsqueda lista: buscador.html?q=Nike
    const busquedaInicial = new URLSearchParams(location.search).get("q");
    if (busquedaInicial) inputBusqueda.value = busquedaInicial;

    llenarFiltro(filtroUbicacion, [], "Todas las ubicaciones");

    buscar(); // muestra todo lo disponible aunque no se haya escrito nada
    inputBusqueda.focus();

    // Las listas de los filtros no traen costos (a diferencia de /catalogo)
    const [colores, tallas, calidades, ubicaciones] = await Promise.allSettled([
        apiFetch("/colores"), apiFetch("/tallas"), apiFetch("/calidades"), apiFetch("/ubicaciones"),
    ]);
    // Las ubicaciones se cargan aparte: es un filtro nuevo y no debe afectar a los demás
    apiFetch("/ubicaciones")
        .then(lista => llenarFiltro(filtroUbicacion, aOpciones(lista.filter(u => u.activa !== false)), "Todas las ubicaciones"))
        .catch(() => { /* sin la lista, el filtro queda en "Todas las ubicaciones" */ });
    if (colores.status === "fulfilled") llenarFiltro(filtroColor, aOpciones(colores.value), "Todos los colores");
    if (tallas.status === "fulfilled") llenarFiltro(filtroTalla, aOpciones(tallas.value), "Todas las tallas");
    if (calidades.status === "fulfilled") llenarFiltro(filtroCalidad, aOpciones(calidades.value), "Todas las calidades");
    // Se incluyen las inactivas: pueden conservar pares
    if (ubicaciones.status === "fulfilled") llenarFiltro(filtroUbicacion, aOpciones(ubicaciones.value), "Todas las ubicaciones");
});