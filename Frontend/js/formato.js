// Utilidades compartidas del Sprint 3.
// Cargar después de api.js en toda página que use estas funciones:
//   <script src="js/formato.js"></script>

// Hace que un campo (o un contenedor con campos dentro) acepte SOLO dígitos:
// sin puntos, comas, signos ni letras. Así "10.00" nunca se convierte en 10.000.
// alRechazar (opcional): función que se llama cuando se bloquea algo, para avisar a la persona.
function restringirADigitos(elemento, alRechazar) {
    const avisar = () => { if (typeof alRechazar === "function") alRechazar(); };

    if (elemento instanceof HTMLInputElement) {
        elemento.setAttribute("inputmode", "numeric");
        elemento.setAttribute("autocomplete", "off");
    }

    // Al escribir: se bloquea cualquier carácter que no sea un dígito
    elemento.addEventListener("beforeinput", evento => {
        if (evento.inputType.startsWith("insert") && evento.data && /\D/.test(evento.data)) {
            evento.preventDefault();
            avisar();
        }
    });

    // Al pegar: si el texto trae algo que no sea dígito (por ejemplo "10.00"), no se pega nada
    elemento.addEventListener("paste", evento => {
        const texto = (evento.clipboardData || window.clipboardData).getData("text");
        if (/\D/.test(texto)) {
            evento.preventDefault();
            avisar();
        }
    });

    // Red de seguridad (arrastrar y soltar, autocompletado): si queda algo raro, se vacía el campo
    elemento.addEventListener("input", evento => {
        const campo = evento.target;
        if (campo instanceof HTMLInputElement && /\D/.test(campo.value)) {
            campo.value = "";
            avisar();
        }
    });
}

// Lee un entero de un campo. Devuelve NaN si no son solo dígitos.
function leerEntero(input) {
    const texto = input.value.trim();
    return /^\d+$/.test(texto) ? Number(texto) : NaN;
}

// 10000 -> "10.000" (así se lo muestra a la persona antes de confirmar)
function miles(numero) {
    return Number(numero).toLocaleString("es-CO");
}

// Marca y modelo primero; el código de la referencia va después y como apoyo.
// Si el backend aún no manda "marca", se muestra solo el modelo.
function textoProducto(v) {
    return [v.marca, v.modelo ?? v.nombre].filter(Boolean).join(" ");
}

// "Nike Air Force 1 · Blanco · 37 · AAA"
function textoVariante(v) {
    return [textoProducto(v), v.color, v.talla, v.calidad].filter(Boolean).join(" · ");
}

// Escapa texto para insertarlo en innerHTML, tanto en contenido como dentro de atributos
// (value="...", data-id="...", href="..."). Es la única versión: no crear copias en las páginas.
function escapar(texto) {
    return String(texto ?? "")
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}