// En local (Live Server) usa el backend del computador; publicado (Vercel) usa el de Render.
// Si Render asigna otra URL al servicio, se cambia solo API_NUBE.
const API_NUBE = "https://zapagest-api.onrender.com/api";
const ES_LOCAL = ["localhost", "127.0.0.1"].includes(location.hostname);
const API_BASE_URL = ES_LOCAL ? "http://localhost:8080/api" : API_NUBE;
const TOKEN_KEY = "jwt_token";
const USER_KEY = "usuario";

function guardarSesion(datos) {
    sessionStorage.setItem(TOKEN_KEY, datos.token);
    sessionStorage.setItem(USER_KEY, JSON.stringify(datos.usuario));
}

function cerrarSesion(redirigir = true) {
    sessionStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(USER_KEY);
    if (redirigir) window.location.href = "login.html";
}

function obtenerUsuarioSesion() {
    const usuario = sessionStorage.getItem(USER_KEY);
    if (!usuario) return null;
    try {
        return JSON.parse(usuario);
    } catch (error) {
        if (!(error instanceof SyntaxError)) throw error;
        cerrarSesion();
        return null;
    }
}

function requerirSesion() {
    if (!sessionStorage.getItem(TOKEN_KEY) || !obtenerUsuarioSesion()) {
        cerrarSesion();
        return false;
    }
    return true;
}

function requerirRol(...roles) {
    const usuario = obtenerUsuarioSesion();
    if (!usuario || !roles.includes(usuario.rol)) {
        window.location.href = "dashboard.html";
        return false;
    }
    return true;
}

async function apiFetch(endpoint, options = {}) {
    const token = sessionStorage.getItem(TOKEN_KEY);
    const headers = new Headers(options.headers || {});
    if (options.body != null && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
    }
    if (token) headers.set("Authorization", `Bearer ${token}`);

    const response = await fetch(`${API_BASE_URL}${endpoint}`, { ...options, headers });
    if (response.status === 401 && endpoint !== "/auth/login") {
        cerrarSesion();
    }

    const data = response.status === 204 ? null : response.headers.get("Content-Type")?.includes("application/json")
        ? await response.json()
        : null;
    if (!response.ok) {
        throw new Error(data?.mensaje || (response.status === 401
            ? "Usuario o contraseña incorrectos"
            : "Ocurrió un error inesperado"));
    }
    return data;
}

// Lee una cantidad escrita por una persona. Acepta 10000, 10.000 y 10,000 (miles con punto o coma).
// Devuelve el entero, o null si no es un entero valido (10.5, 10,5, texto, vacio...).
function parsearCantidad(texto) {
    const limpio = String(texto ?? "").trim();
    if (/^[1-9]\d{0,2}(\.\d{3})+$/.test(limpio) || /^[1-9]\d{0,2}(,\d{3})+$/.test(limpio)) {
        return Number(limpio.replace(/[.,]/g, ""));
    }
    if (/^\d{1,10}$/.test(limpio)) return Number(limpio);
    return null;
}

// Texto de error para mostrar a la persona: distingue la caída de red del mensaje del backend.
function textoError(error) {
    return error instanceof TypeError ? "No se pudo conectar con el servidor." : error.message;
}