// ===== PERMISOS =====
// Quién puede hacer cada acción es una decisión del Product Owner: ajústalo aquí.
const ACCIONES = {
    solicitar: ["DUENO", "ADMIN"],
    despachar: ["DUENO", "ADMIN"],
    recibir: ["DUENO", "ADMIN"],
    rechazar: ["DUENO", "ADMIN"],
    diferencia: ["DUENO", "ADMIN"], // doc 6.2: llegó otra cantidad u otra referencia
    cancelar: ["DUENO", "ADMIN"],
};
const tienePermiso = requerirRol(...new Set(Object.values(ACCIONES).flat()));
if (!tienePermiso) document.querySelector(".dashboard").hidden = true;

const rolActual = obtenerUsuarioSesion()?.rol;
const puede = accion => ACCIONES[accion].includes(rolActual);

// ===== PERMISOS POR UBICACIÓN DEL USUARIO =====
// ACTIVADO: cada usuario (menos el Dueño) pertenece a una ubicación. Si el backend aún no devuelve estos datos,
// el Administrador no verá botones de acción: pon false para volver a "cualquier ubicación". Requiere en el backend:
//   - el usuario de la sesión trae ubicacionId (obtenerUsuarioSesion().ubicacionId)
//   - cada traslado trae origenId y destinoId
//   - el backend aplica la MISMA regla (la pantalla solo oculta botones)
// Reglas propuestas (el DUENO siempre puede todo):
//   solicitar / cancelar → origen o destino es su ubicación
//   despachar            → el origen es su ubicación
//   recibir / rechazar   → el destino es su ubicación
const USAR_UBICACION_DE_USUARIO = true;
const ubicacionUsuario = obtenerUsuarioSesion()?.ubicacionId;

function puedeEn(accion, origenId, destinoId) {
    if (!puede(accion)) return false;
    if (!USAR_UBICACION_DE_USUARIO || rolActual === "DUENO") return true;
    if (accion === "rechazar" && rolActual === "ADMIN") return true; // doc 5.3: cualquier Administrador, desde cualquier ubicación
    const mia = String(ubicacionUsuario ?? "");
    if (!mia) return false; // sin ubicación asignada no puede operar traslados
    const origen = String(origenId), destino = String(destinoId);
    switch (accion) {
        case "solicitar":
        case "cancelar": return origen === mia || destino === mia;
        case "despachar": return origen === mia;
        case "recibir":
        case "diferencia": return destino === mia;
        default: return false;
    }
}

// Reglas de cantidad
const MAX_PARES = 100000;
const MIN_MOTIVO = 5;

// Los estados de un traslado (y los que lo cortan: cancelado y rechazado)
const ESTADOS = {
    SOLICITADO: { texto: "Solicitado", icono: "fa-clipboard-list", paso: 0 },
    EN_MOVIMIENTO: { texto: "En movimiento", icono: "fa-truck-fast", paso: 1 },
    LLEGO: { texto: "Llegó al local", icono: "fa-circle-check", paso: 2 },
    RECHAZADO: { texto: "Llegada rechazada", icono: "fa-circle-xmark", paso: -1 },
    CANCELADO: { texto: "Cancelado", icono: "fa-ban", paso: -1 },
};

// ===== ELEMENTOS DEL HTML =====
const form = document.getElementById("trasladoForm");
const selOrigen = document.getElementById("origen");
const selDestino = document.getElementById("destino");
const selVariante = document.getElementById("variante");
const inputCantidad = document.getElementById("cantidad");
const disponibleHint = document.getElementById("disponible");
const botonGuardar = document.getElementById("guardarBtn");
const mensaje = document.getElementById("mensaje");
const contador = document.getElementById("contador");
const tbody = document.querySelector("#tablaTraslados tbody");
const textoVacio = document.getElementById("vacio");
const chips = document.querySelectorAll(".chips-estado button");

// Ventana de rechazo
const dialogoRechazo = document.getElementById("rechazoDialog");
const formRechazo = document.getElementById("rechazoForm");
const rechazoResumen = document.getElementById("rechazoResumen");
const rechazoMotivo = document.getElementById("rechazoMotivo");
const rechazoError = document.getElementById("rechazoError");
const rechazoConfirmar = document.getElementById("rechazoConfirmar");
const rechazoCancelar = document.getElementById("rechazoCancelar");

let ubicaciones = [];
let existencias = [];   // variantes con stock en el origen elegido
let traslados = [];
let filtroEstado = "";
let pedidoExistencias = 0; // ignora respuestas viejas al cambiar de origen
let trasladoRechazando = null;

// ===== ACCESO A DATOS (API) =====
//   GET   /api/ubicaciones
//   GET   /api/inventario/existencias?ubicacionId=  → [{ varianteId, referencia, modelo, color, talla, calidad, cantidad }]
//   POST  /api/traslados { origenId, destinoId, varianteId, cantidad } → 201 traslado
//   GET   /api/traslados
//   PATCH /api/traslados/{id}/despachar | /recibir | /cancelar → traslado actualizado
//   PATCH /api/traslados/{id}/rechazar { motivo } → traslado actualizado (estado RECHAZADO)   ← NUEVO: lo debe crear el backend
// Errores: { mensaje } con 400 (regla de negocio), 403 (sin permiso), 404 y 409 (estado no permitido).

function obtenerUbicaciones() {
    return apiFetch("/ubicaciones");
}

function obtenerExistencias(ubicacionId) {
    return apiFetch(`/inventario/existencias?ubicacionId=${ubicacionId}`);
}

function listarTraslados() {
    return apiFetch("/traslados");
}

function crearTraslado(datos) {
    return apiFetch("/traslados", { method: "POST", body: JSON.stringify(datos) });
}

// accion: "despachar" | "recibir" | "cancelar" | "rechazar" (este último con { motivo })
function cambiarEstadoTraslado(id, accion, datos) {
    const opciones = { method: "PATCH" };
    if (datos) opciones.body = JSON.stringify(datos);
    return apiFetch(`/traslados/${id}/${accion}`, opciones);
}

// ===== UTILIDADES =====

function mostrarMensaje(texto, tipo) {
    mensaje.textContent = texto;
    mensaje.className = "mensaje " + (tipo || "");
}

function textoError(error) {
    return error instanceof TypeError ? "No se pudo conectar con el servidor." : error.message;
}

function escapar(texto) {
    const div = document.createElement("div");
    div.textContent = texto ?? "";
    return div.innerHTML.replace(/"/g, "&quot;");
}

function llenarSelect(select, opciones, textoInicial) {
    select.innerHTML =
        `<option value="">${textoInicial}</option>` +
        opciones.map(o => `<option value="${escapar(String(o.valor))}">${escapar(o.texto)}</option>`).join("");
    select.disabled = opciones.length === 0;
}

// Primero el nombre (marca + modelo) y después la referencia, que se conserva
const nombreProducto = textoProducto;
const descripcionVariante = v => `${nombreProducto(v)} (${v.referencia}) · ${v.color} · ${v.talla} · ${v.calidad}`;
const nombreUbicacion = id => ubicaciones.find(u => String(u.id) === String(id))?.nombre ?? "";
const fechaCorta = iso => iso ? new Date(iso).toLocaleString("es-CO", { dateStyle: "short", timeStyle: "short" }) : "";
// miles, leerEntero, restringirADigitos y textoProducto vienen de js/formato.js
const formatoNumero = miles;

// ===== CAMPO DE CANTIDAD: SOLO DÍGITOS =====
// restringirADigitos (formato.js) evita el error de "10.00" = 10.000
restringirADigitos(inputCantidad, () =>
    mostrarMensaje("La cantidad solo puede tener números, sin puntos ni comas.", "error"));

// ===== FORMULARIO: NUEVO TRASLADO =====

function llenarDestinos() {
    const origen = selOrigen.value;
    const actual = selDestino.value;
    const opciones = ubicaciones.filter(u => String(u.id) !== origen).map(u => ({ valor: u.id, texto: u.nombre }));
    llenarSelect(selDestino, opciones, origen ? "Elige el destino" : "Elige primero el origen");
    if (opciones.some(o => String(o.valor) === actual)) selDestino.value = actual;
}

async function cargarExistencias() {
    const origen = selOrigen.value;
    const pedido = ++pedidoExistencias;
    existencias = [];
    disponibleHint.hidden = true;

    if (!origen) {
        llenarSelect(selVariante, [], "Elige primero el origen");
        return;
    }
    llenarSelect(selVariante, [], "Cargando...");
    try {
        const lista = await obtenerExistencias(origen);
        if (pedido !== pedidoExistencias) return; // el usuario ya cambió de origen
        existencias = lista;
        llenarSelect(selVariante,
            lista.map(v => ({ valor: v.varianteId, texto: `${descripcionVariante(v)} (${formatoNumero(v.cantidad)} disponibles)` })),
            lista.length ? "Elige la variante" : "Sin existencias en este origen");
    } catch (error) {
        if (pedido !== pedidoExistencias) return;
        llenarSelect(selVariante, [], "No se pudo cargar");
        mostrarMensaje(textoError(error), "error");
    }
}

function varianteElegida() {
    return existencias.find(v => String(v.varianteId) === selVariante.value);
}

selOrigen.addEventListener("change", () => {
    llenarDestinos();
    cargarExistencias();
    mostrarMensaje("", "");
});

selVariante.addEventListener("change", () => {
    const v = varianteElegida();
    disponibleHint.hidden = !v;
    if (v) {
        disponibleHint.textContent = `Disponible en ${nombreUbicacion(selOrigen.value)}: ${formatoNumero(v.cantidad)} pares`;
    }
});

form.addEventListener("submit", async event => {
    event.preventDefault();
    if (!puede("solicitar")) return mostrarMensaje("Tu rol no puede solicitar traslados.", "error");
    if (!puedeEn("solicitar", selOrigen.value, selDestino.value)) {
        return mostrarMensaje("Solo puedes solicitar traslados que salgan de tu ubicación o lleguen a ella.", "error");
    }

    const variante = varianteElegida();
    const cantidad = parsearCantidad(inputCantidad.value);

    if (!selOrigen.value) return mostrarMensaje("Elige el origen.", "error");
    if (!selDestino.value) return mostrarMensaje("Elige el destino.", "error");
    if (selOrigen.value === selDestino.value) return mostrarMensaje("El origen y el destino deben ser distintos.", "error");
    if (!variante) return mostrarMensaje("Elige la variante que vas a trasladar.", "error");
    if (cantidad === null) {
        inputCantidad.focus();
        return mostrarMensaje("Escribe la cantidad con números (puedes usar 10.000 o 10,000), sin decimales ni letras.", "error");
    }
    if (cantidad < 1) {
        inputCantidad.focus();
        return mostrarMensaje("La cantidad debe ser de al menos 1 par.", "error");
    }
    if (cantidad > MAX_PARES) {
        inputCantidad.focus();
        return mostrarMensaje(`La cantidad máxima por traslado es ${formatoNumero(MAX_PARES)} pares.`, "error");
    }
    if (cantidad > variante.cantidad) {
        inputCantidad.focus();
        return mostrarMensaje(`Solo hay ${formatoNumero(variante.cantidad)} pares en el origen.`, "error");
    }

    const origenNombre = nombreUbicacion(selOrigen.value);
    const destinoNombre = nombreUbicacion(selDestino.value);

    // Confirmación antes de enviar
    const aviso = `¿Solicitar el traslado de ${formatoNumero(cantidad)} pares de ${descripcionVariante(variante)} ` +
        `de ${origenNombre} a ${destinoNombre}?`;
    if (!confirm(aviso)) return;

    const datos = {
        origenId: Number(selOrigen.value),
        destinoId: Number(selDestino.value),
        varianteId: variante.varianteId,
        cantidad,
    };

    botonGuardar.disabled = true; // evita doble clic
    try {
        await crearTraslado(datos);
        mostrarMensaje(`Traslado solicitado: ${formatoNumero(cantidad)} pares de ${descripcionVariante(variante)} de ${origenNombre} a ${destinoNombre}.`, "ok");
        selVariante.value = inputCantidad.value = "";
        disponibleHint.hidden = true;
        await cargarTraslados();
    } catch (error) {
        mostrarMensaje(textoError(error), "error");
    } finally {
        botonGuardar.disabled = false;
    }
});

// ===== LISTA DE TRASLADOS =====

function pasosHtml(estado) {
    const actual = ESTADOS[estado]?.paso ?? -1;
    if (actual < 0) return "";
    const iconos = ["fa-clipboard-list", "fa-truck-fast", "fa-circle-check"];
    const llego = estado === "LLEGO";
    return `<div class="pasos" aria-hidden="true">` + iconos.map((icono, i) => {
        const clase = llego || i < actual ? "hecho" : i === actual ? "actual" : "";
        const linea = i > 0 ? `<span class="paso-linea ${llego || i <= actual ? "hecha" : ""}"></span>` : "";
        return `${linea}<span class="paso ${clase}"><i class="fa-solid ${icono}"></i></span>`;
    }).join("") + `</div>`;
}

function boton(accion, texto, icono, id, extra = "") {
    return `<button type="button" class="btn-traslado ${extra}" data-accion="${accion}" data-id="${escapar(String(id))}">
        <i class="fa-solid ${icono}"></i> ${texto}</button>`;
}

function accionesHtml(t) {
    const botones = [];
    if (t.estado === "SOLICITADO") {
        if (puedeEn("despachar", t.origenId, t.destinoId)) botones.push(boton("despachar", "Despachar", "fa-truck-fast", t.id));
        if (puedeEn("cancelar", t.origenId, t.destinoId)) botones.push(boton("cancelar", "Cancelar", "fa-xmark", t.id, "peligro"));
    } else if (t.estado === "EN_MOVIMIENTO") {
        if (puedeEn("recibir", t.origenId, t.destinoId)) botones.push(boton("recibir", "Confirmar llegada", "fa-circle-check", t.id));
        if (puedeEn("diferencia", t.origenId, t.destinoId)) botones.push(boton("diferencia", "Llegó distinto", "fa-scale-unbalanced", t.id));
        if (puedeEn("rechazar", t.origenId, t.destinoId)) botones.push(boton("rechazar", "Rechazar llegada", "fa-circle-xmark", t.id, "peligro"));
    }
    return botones.length ? `<div class="acciones-traslado">${botones.join("")}</div>` : "<small>—</small>";
}

function dibujarTraslados() {
    const visibles = traslados.filter(t => !filtroEstado || t.estado === filtroEstado);

    tbody.innerHTML = visibles.map(t => {
        const e = ESTADOS[t.estado] ?? { texto: t.estado, icono: "fa-circle-question" };
        const fecha = t.rechazadoEn ?? t.recibidoEn ?? t.despachadoEn ?? t.solicitadoEn;
        const motivo = t.estado === "RECHAZADO" && t.motivoRechazo
            ? `<small class="motivo-rechazo">Motivo: ${escapar(t.motivoRechazo)}</small>` : "";
        const correccion = t.motivoCorreccion
            ? `<small class="motivo-correccion">Llegó: ${escapar(formatoNumero(t.cantidadRecibida))} pares`
              + `${t.varianteRecibida ? " de " + escapar(t.varianteRecibida) : ""} · Motivo: ${escapar(t.motivoCorreccion)}</small>` : "";
        return `<tr>
            <td>#${escapar(String(t.id))}<br><small>${escapar(fechaCorta(fecha))}</small></td>
            <td>${escapar(descripcionVariante(t))}</td>
            <td class="ruta">${escapar(t.origen)}<i class="fa-solid fa-arrow-right"></i>${escapar(t.destino)}</td>
            <td>${escapar(formatoNumero(t.cantidad))}</td>
            <td><span class="estado-traslado est-${escapar(String(t.estado).toLowerCase())}">
                <i class="fa-solid ${e.icono}"></i> ${escapar(e.texto)}</span>${pasosHtml(t.estado)}${motivo}${correccion}</td>
            <td>${accionesHtml(t)}</td>
        </tr>`;
    }).join("");

    textoVacio.hidden = visibles.length > 0;
    contador.textContent = visibles.length;
}

async function cargarTraslados() {
    traslados = await listarTraslados();
    dibujarTraslados();
}

chips.forEach(chip => chip.addEventListener("click", () => {
    filtroEstado = chip.dataset.estado;
    chips.forEach(c => c.classList.toggle("activo", c === chip));
    dibujarTraslados();
}));

const AVISOS = {
    despachar: t => `¿Despachar ${formatoNumero(t.cantidad)} pares de ${descripcionVariante(t)} desde ${t.origen}? Saldrán de su inventario y quedarán En movimiento.`,
    recibir: t => `¿Confirmar que llegaron ${formatoNumero(t.cantidad)} pares de ${descripcionVariante(t)} a ${t.destino}? Se sumarán a su inventario.`,
    cancelar: t => `¿Cancelar el traslado #${t.id}?`,
};
const EXITOS = {
    despachar: "Traslado despachado: ahora está En movimiento.",
    recibir: "Llegada confirmada: la mercancía ya está en el destino.",
    cancelar: "Traslado cancelado.",
    rechazar: "Llegada rechazada: quedó registrado el motivo.",
};

// ===== RECHAZAR LLEGADA (ventana con motivo) =====

function abrirRechazo(t) {
    if (!dialogoRechazo) return mostrarMensaje("Falta actualizar traslados.html (la ventana del motivo de rechazo).", "error");
    trasladoRechazando = t;
    rechazoResumen.textContent =
        `Traslado #${t.id}: ${formatoNumero(t.cantidad)} pares de ${descripcionVariante(t)} de ${t.origen} a ${t.destino}.`;
    rechazoMotivo.value = "";
    rechazoError.textContent = "";
    rechazoConfirmar.disabled = false;
    dialogoRechazo.showModal();
    rechazoMotivo.focus();
}

function cerrarRechazo() {
    trasladoRechazando = null;
    dialogoRechazo.close();
}

rechazoCancelar?.addEventListener("click", cerrarRechazo);
dialogoRechazo?.addEventListener("cancel", () => { trasladoRechazando = null; }); // tecla Esc

formRechazo?.addEventListener("submit", async event => {
    event.preventDefault(); // evita que method="dialog" cierre la ventana antes de validar
    const t = trasladoRechazando;
    if (!t || !puedeEn("rechazar", t.origenId, t.destinoId)) return;

    const motivo = rechazoMotivo.value.trim();
    if (motivo.length < MIN_MOTIVO) {
        rechazoError.textContent = `Escribe el motivo (mínimo ${MIN_MOTIVO} caracteres).`;
        rechazoMotivo.focus();
        return;
    }

    rechazoConfirmar.disabled = true;
    try {
        await cambiarEstadoTraslado(t.id, "rechazar", { motivo });
        cerrarRechazo();
        mostrarMensaje(EXITOS.rechazar, "ok");
        await Promise.all([cargarTraslados(), cargarExistencias()]);
    } catch (error) {
        rechazoError.textContent = textoError(error);
        rechazoConfirmar.disabled = false;
    }
});

// ===== LLEGÓ DISTINTO (doc 6.2: otra cantidad u otra referencia) =====
// PATCH /api/traslados/{id}/recibir-con-diferencia { cantidadRecibida, motivo, referenciaId?, colorId?, tallaId?, calidadId? }
const dialogoDif = document.getElementById("diferenciaDialog");
const difPor = id => document.getElementById(id);
let trasladoDif = null;
let modelosDif = null;

function opcionesSelect(select, lista, inicial) {
    select.innerHTML = `<option value="">${inicial}</option>` +
        lista.map(o => `<option value="${escapar(String(o.id))}">${escapar(o.nombre)}</option>`).join("");
}

async function abrirDiferencia(t) {
    if (!dialogoDif) return mostrarMensaje("Falta actualizar traslados.html (ventana de llegada distinta).", "error");
    trasladoDif = t;
    difPor("difResumen").textContent = `Traslado #${t.id}: se registraron ${formatoNumero(t.cantidad)} pares de ${descripcionVariante(t)}.`;
    difPor("difCantidad").value = String(t.cantidad);
    difPor("difOtra").checked = false;
    difPor("difOtraCampos").hidden = true;
    difPor("difMotivo").value = "";
    difPor("difError").textContent = "";
    difPor("difConfirmar").disabled = false;
    dialogoDif.showModal();
    difPor("difCantidad").focus();
}

difPor("difOtra")?.addEventListener("change", async e => {
    difPor("difOtraCampos").hidden = !e.target.checked;
    if (!e.target.checked || modelosDif) return;
    try {
        modelosDif = await apiFetch("/catalogo");
        opcionesSelect(difPor("difReferencia"), modelosDif.filter(m => m.activa !== false)
            .map(m => ({ id: m.id, nombre: `${m.marca ? m.marca + " " : ""}${m.nombre} (${m.referencia})` })), "Elige la referencia que llegó");
    } catch (error) { difPor("difError").textContent = textoError(error); }
});

difPor("difReferencia")?.addEventListener("change", async e => {
    for (const id of ["difColor", "difTalla", "difCalidad"]) opcionesSelect(difPor(id), [], "Elige primero la referencia");
    if (!e.target.value) return;
    try {
        const o = await apiFetch(`/catalogo/${encodeURIComponent(e.target.value)}/opciones`);
        opcionesSelect(difPor("difColor"), o.colores, "Color");
        opcionesSelect(difPor("difTalla"), o.tallas, "Talla");
        opcionesSelect(difPor("difCalidad"), o.calidades, "Calidad");
    } catch (error) { difPor("difError").textContent = textoError(error); }
});

difPor("difCancelar")?.addEventListener("click", () => { trasladoDif = null; dialogoDif.close(); });

difPor("difForm")?.addEventListener("submit", async event => {
    event.preventDefault();
    const t = trasladoDif;
    if (!t) return;
    const error = difPor("difError");
    const cantidad = parsearCantidad(difPor("difCantidad").value);
    const motivo = difPor("difMotivo").value.trim();
    if (cantidad === null || cantidad < 1) return void (error.textContent = "Escribe cuántos pares llegaron (al menos 1).");
    if (motivo.length < MIN_MOTIVO) return void (error.textContent = `Escribe el motivo (mínimo ${MIN_MOTIVO} caracteres).`);
    const datos = { cantidadRecibida: cantidad, motivo };
    let llego = descripcionVariante(t);
    if (difPor("difOtra").checked) {
        const ids = ["difReferencia", "difColor", "difTalla", "difCalidad"].map(id => difPor(id).value);
        if (ids.some(v => !v)) return void (error.textContent = "Elige la referencia, el color, la talla y la calidad que llegaron.");
        [datos.referenciaId, datos.colorId, datos.tallaId, datos.calidadId] = ids.map(Number);
        llego = ["difReferencia", "difColor", "difTalla", "difCalidad"].map(id => difPor(id).selectedOptions[0].text).join(" · ");
    }
    if (!confirm(`Se registraron ${formatoNumero(t.cantidad)} pares de ${descripcionVariante(t)}.\n`
        + `Llegaron ${formatoNumero(cantidad)} pares de ${llego}.\n¿Guardar la corrección?`)) return;
    difPor("difConfirmar").disabled = true;
    try {
        await cambiarEstadoTraslado(t.id, "recibir-con-diferencia", datos);
        trasladoDif = null;
        dialogoDif.close();
        mostrarMensaje("Llegada registrada con la corrección: quedó guardado lo enviado, lo recibido y el motivo.", "ok");
        await Promise.all([cargarTraslados(), cargarExistencias()]);
    } catch (e) {
        error.textContent = textoError(e);
        difPor("difConfirmar").disabled = false;
    }
});

// ===== ACCIONES DE LA TABLA =====

tbody.addEventListener("click", async event => {
    const boton = event.target.closest(".btn-traslado");
    if (!boton) return;

    const accion = boton.dataset.accion;
    const t = traslados.find(x => String(x.id) === boton.dataset.id);
    if (!t || !puedeEn(accion, t.origenId, t.destinoId)) return;

    if (accion === "rechazar") return abrirRechazo(t);
    if (accion === "diferencia") return abrirDiferencia(t);
    if (!confirm(AVISOS[accion](t))) return;

    boton.disabled = true;
    try {
        await cambiarEstadoTraslado(t.id, accion);
        mostrarMensaje(EXITOS[accion], "ok");
        await Promise.all([cargarTraslados(), cargarExistencias()]); // el stock del origen pudo cambiar
    } catch (error) {
        mostrarMensaje(textoError(error), "error"); // 400, 403, 404 y 409 llegan como { mensaje }
        boton.disabled = false;
    }
});

// ===== CARGA INICIAL =====

document.addEventListener("DOMContentLoaded", async () => {
    llenarSelect(selOrigen, [], "Cargando...");
    llenarSelect(selDestino, [], "Elige primero el origen");
    llenarSelect(selVariante, [], "Elige primero el origen");
    if (!puede("solicitar")) form.closest(".panel").hidden = true;

    // Cada carga es independiente: si una falla, las demás siguen funcionando
    const [rUbicaciones, rTraslados] = await Promise.allSettled([obtenerUbicaciones(), listarTraslados()]);

    if (rUbicaciones.status === "fulfilled") {
        ubicaciones = rUbicaciones.value.filter(u => u.activa !== false); // una ubicación inactiva no participa
        llenarSelect(selOrigen, ubicaciones.map(u => ({ valor: u.id, texto: u.nombre })),
            ubicaciones.length ? "Elige el origen" : "No hay ubicaciones activas");
    }
    if (rTraslados.status === "fulfilled") {
        traslados = rTraslados.value;
        dibujarTraslados();
    }
    const fallo = [rUbicaciones, rTraslados].find(r => r.status === "rejected");
    if (fallo) mostrarMensaje(textoError(fallo.reason), "error");
});