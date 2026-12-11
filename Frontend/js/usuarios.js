// ===== PERMISOS =====
// Solo el dueño lista y crea usuarios (lo exige también el backend).
// Si el rol no puede entrar, requerirRol redirige al dashboard.
const esDueno = requerirRol("DUENO");
if (!esDueno) document.querySelector(".dashboard").hidden = true;

// ===== ELEMENTOS DEL HTML =====
const formUsuario = document.getElementById("usuarioForm");
const mensajeUsuario = document.getElementById("mensaje");
const botonGuardarUsuario = document.getElementById("guardarBtn");
const cuerpoTablaUsuarios = document.querySelector("#tablaUsuarios tbody");
const contadorUsuarios = document.getElementById("contador");
const textoSinUsuarios = document.getElementById("vacio");
const buscadorUsuarios = document.getElementById("searchInput");
const selRolUsuario = document.getElementById("rol");
const selUbicacionUsuario = document.getElementById("ubicacion");
const etiquetaUbicacion = document.querySelector('label[for="ubicacion"]');

let usuarios = [];
let ubicaciones = []; // ubicaciones activas, para el formulario y para cambiar la de cada usuario
const sesionActual = obtenerUsuarioSesion();

// Roles del backend → texto que ve el usuario
const ETIQUETAS_ROL = { DUENO: "Dueño", ADMIN: "Administrador", VENDEDOR: "Vendedor" };

function etiquetaRol(rol) {
    return ETIQUETAS_ROL[rol] || rol || "";
}

// ===== UTILIDADES =====

function mostrarMensajeUsuario(texto, tipo = "") {
    mensajeUsuario.textContent = texto;
    mensajeUsuario.className = `mensaje ${tipo}`;
}

// "Failed to fetch" = el backend no responde
function textoError(error) {
    return error instanceof TypeError ? "No se pudo conectar con el servidor." : error.message;
}

// Evita que se inserte HTML escrito por el usuario en la tabla
function escaparUsuario(texto) {
    const elemento = document.createElement("span");
    elemento.textContent = texto ?? "";
    return elemento.innerHTML;
}

// ===== UBICACIÓN DEL USUARIO =====
// Decisión del PO: todo usuario (menos el Dueño) pertenece a una ubicación; de ella depende
// qué puede hacer en Traslados. El Dueño no tiene ubicación fija: actúa en todas.

const nombreUbicacion = id => ubicaciones.find(u => String(u.id) === String(id))?.nombre ?? "";

function llenarUbicaciones() {
    const actual = selUbicacionUsuario.value;
    selUbicacionUsuario.innerHTML =
        `<option value="">${ubicaciones.length ? "Elige la ubicación" : "No hay ubicaciones activas"}</option>` +
        ubicaciones.map(u => `<option value="${escaparUsuario(String(u.id))}">${escaparUsuario(u.nombre)}</option>`).join("");
    if (ubicaciones.some(u => String(u.id) === actual)) selUbicacionUsuario.value = actual;
    actualizarObligatoriedadUbicacion();
}

// Obligatoria para Administrador y Vendedor; el Dueño no la lleva
function actualizarObligatoriedadUbicacion() {
    const dueno = selRolUsuario.value === "DUENO";
    selUbicacionUsuario.required = !dueno;
    selUbicacionUsuario.disabled = dueno;
    if (dueno) selUbicacionUsuario.value = "";
    if (etiquetaUbicacion) etiquetaUbicacion.textContent = dueno ? "Ubicación (el Dueño actúa en todas)" : "Ubicación";
}

selRolUsuario.addEventListener("change", actualizarObligatoriedadUbicacion);

function celdaUbicacion(usuario) {
    if (usuario.rol === "DUENO") return "<small>Todas</small>";
    if (ubicaciones.length === 0) return escaparUsuario(usuario.ubicacion ?? nombreUbicacion(usuario.ubicacionId) ?? "") || "<small>—</small>";
    const opciones = ubicaciones.map(u =>
        `<option value="${escaparUsuario(String(u.id))}" ${String(u.id) === String(usuario.ubicacionId) ? "selected" : ""}>${escaparUsuario(u.nombre)}</option>`
    ).join("");
    return `<select class="ubicacion-usuario" data-id="${escaparUsuario(String(usuario.id))}" aria-label="Ubicación de ${escaparUsuario(usuario.nombre)}">
        <option value="" ${usuario.ubicacionId == null ? "selected" : ""}>Sin ubicación</option>${opciones}</select>`;
}

// ===== PANTALLA =====

function dibujarUsuarios() {
    const filtro = (buscadorUsuarios?.value ?? "").trim().toLowerCase(); // el buscador puede no existir en la página
    const visibles = usuarios.filter(usuario =>
        `${usuario.nombre} ${usuario.username} ${etiquetaRol(usuario.rol)} ${usuario.ubicacion ?? nombreUbicacion(usuario.ubicacionId)}`.toLowerCase().includes(filtro)
    );

    cuerpoTablaUsuarios.innerHTML = visibles.map(usuario => {
        const activo = usuario.activo !== false;
        const esYo = sesionActual && String(sesionActual.id) === String(usuario.id);
        return `
        <tr>
            <td>${escaparUsuario(usuario.nombre)}</td>
            <td>${escaparUsuario(usuario.username)}</td>
            <td>${escaparUsuario(etiquetaRol(usuario.rol))}</td>
            <td>${celdaUbicacion(usuario)}</td>
            <td><span class="estado ${activo ? "activa" : "inactiva"}">${activo ? "Activo" : "Inactivo"}</span></td>
            <td><button type="button" class="btn-estado btn-cambiar-estado"
                data-id="${escaparUsuario(String(usuario.id))}" data-activo="${activo}"
                ${esYo ? 'disabled title="No puedes desactivarte a ti mismo"' : ""}>
                ${activo ? "Desactivar" : "Activar"}</button></td>
        </tr>`;
    }).join("");

    contadorUsuarios.textContent = String(usuarios.length);
    textoSinUsuarios.hidden = usuarios.length > 0;
}

async function cargarUsuarios() {
    usuarios = await apiFetch("/usuarios");
    dibujarUsuarios();
}

async function cargarUbicaciones() {
    const lista = await apiFetch("/ubicaciones");
    ubicaciones = lista.filter(u => u.activa !== false); // una ubicación inactiva no se asigna
    llenarUbicaciones();
}

// ===== EVENTOS =====

formUsuario.addEventListener("submit", async event => {
    event.preventDefault();
    if (!esDueno) return;
    if (!formUsuario.reportValidity()) return;

    const dueno = formUsuario.elements.rol.value === "DUENO";
    if (!dueno && !selUbicacionUsuario.value) {
        selUbicacionUsuario.focus();
        return mostrarMensajeUsuario("Elige la ubicación del usuario.", "error");
    }

    const datos = {
        nombre: formUsuario.elements.nombre.value.trim(),
        username: formUsuario.elements.username.value.trim(),
        password: formUsuario.elements.password.value,
        rol: formUsuario.elements.rol.value,
        ubicacionId: dueno ? null : Number(selUbicacionUsuario.value),
    };

    botonGuardarUsuario.disabled = true; // evita doble clic
    try {
        await apiFetch("/usuarios", { method: "POST", body: JSON.stringify(datos) });
        formUsuario.reset();
        actualizarObligatoriedadUbicacion();
        mostrarMensajeUsuario("Usuario creado.", "ok");
        await cargarUsuarios();
    } catch (error) {
        mostrarMensajeUsuario(textoError(error), "error");
    } finally {
        botonGuardarUsuario.disabled = false;
    }
});

if (esDueno) {
    buscadorUsuarios?.addEventListener("input", dibujarUsuarios);

    // Cambiar la ubicación de un usuario ya creado: PATCH /api/usuarios/{id} con { ubicacionId }
    cuerpoTablaUsuarios.addEventListener("change", async event => {
        const select = event.target.closest(".ubicacion-usuario");
        if (!select) return;

        const usuario = usuarios.find(u => String(u.id) === select.dataset.id);
        if (!select.value) {
            mostrarMensajeUsuario("Un usuario que no es Dueño necesita una ubicación.", "error");
            return dibujarUsuarios();
        }
        if (!confirm(`¿Cambiar a ${usuario?.nombre ?? "este usuario"} a ${select.selectedOptions[0].text}? Cambian sus permisos en Traslados.`)) {
            return dibujarUsuarios();
        }

        select.disabled = true;
        try {
            await apiFetch(`/usuarios/${select.dataset.id}`, {
                method: "PATCH",
                body: JSON.stringify({ ubicacionId: Number(select.value) }),
            });
            mostrarMensajeUsuario("Ubicación actualizada.", "ok");
            await cargarUsuarios();
        } catch (error) {
            mostrarMensajeUsuario(textoError(error), "error");
            await cargarUsuarios().catch(() => dibujarUsuarios());
        }
    });

    // Activar / desactivar: PATCH /api/usuarios/{id} con { activo } (solo el dueño; no puede desactivarse a sí mismo)
    cuerpoTablaUsuarios.addEventListener("click", async event => {
        const boton = event.target.closest(".btn-cambiar-estado");
        if (!boton) return;

        const usuario = usuarios.find(u => String(u.id) === boton.dataset.id);
        const activar = boton.dataset.activo !== "true";
        if (!activar && !confirm(`¿Desactivar a ${usuario?.nombre ?? "este usuario"}? Perderá el acceso de inmediato.`)) return;

        boton.disabled = true;
        try {
            await apiFetch(`/usuarios/${boton.dataset.id}`, {
                method: "PATCH",
                body: JSON.stringify({ activo: activar }),
            });
            mostrarMensajeUsuario(activar ? "Usuario activado." : "Usuario desactivado.", "ok");
            await cargarUsuarios();
        } catch (error) {
            mostrarMensajeUsuario(textoError(error), "error");
            boton.disabled = false;
        }
    });

    actualizarObligatoriedadUbicacion();
    // Primero las ubicaciones (la tabla las usa para dibujar el selector de cada fila)
    cargarUbicaciones()
        .catch(error => mostrarMensajeUsuario(textoError(error), "error"))
        .finally(() => cargarUsuarios().catch(error => mostrarMensajeUsuario(textoError(error), "error")));
}