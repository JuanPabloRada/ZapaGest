// HU-16 · Registrar una venta.
// Una venta puede sacar pares de varias ubicaciones, en una sola transacción (todo o nada).
// No guarda vendedor ni cliente. El precio de cada línea arranca en el sugerido,
// se puede cambiar, pero nunca por debajo del mínimo.
(() => {
    // ===== PERMISOS =====
    // Decisión del PO: quién puede vender. Ajústalo aquí.
    const ROLES_VENTA = ["DUENO", "ADMIN", "VENDEDOR"];
    const tienePermiso = requerirRol(...ROLES_VENTA);
    if (!tienePermiso) {
        document.querySelector(".dashboard").hidden = true;
        return;
    }

    // MOCK: pasa a true cuando existan GET /api/ventas/disponibles y POST /api/ventas
    const USAR_API_VENTAS = false;

    // ===== ELEMENTOS DEL HTML =====
    const formLinea = document.getElementById("lineaForm");
    const selVariante = document.getElementById("variante");
    const selUbicacion = document.getElementById("ubicacion");
    const inputCantidad = document.getElementById("cantidad");
    const disponibleHint = document.getElementById("disponible");
    const mensajeLinea = document.getElementById("mensajeLinea");
    const tbody = document.querySelector("#tablaLineas tbody");
    const textoVacio = document.getElementById("vacio");
    const totalPares = document.getElementById("totalPares");
    const totalVenta = document.getElementById("totalVenta");
    const botonVenta = document.getElementById("ventaBtn");
    const mensaje = document.getElementById("mensaje");
    const selMetodoPago = document.getElementById("metodoPago");

    let disponibles = [];  // variantes con stock: se cargan del backend
    let lineas = [];       // { varianteId, ubicacionId, cantidad, precio (texto del campo) }

    // ===== ACCESO A DATOS =====
    // Contrato propuesto (para acordar con Joseph antes de conectar):
    //   GET  /api/ventas/disponibles → [{ varianteId, referencia, marca, modelo, color, talla, calidad,
    //                                      precioSugerido, precioMinimo,
    //                                      ubicaciones: [{ ubicacionId, ubicacion, cantidad }] }]
    //        (solo variantes que existen y tienen stock, en ubicaciones activas)
    //   POST /api/ventas { lineas: [{ varianteId, ubicacionId, cantidad, precioUnitario }] }
    //        → 201 { id, fecha, total, lineas }
    // Errores como { mensaje }: 400 (precio bajo el mínimo, stock insuficiente) y
    // 409 (otra venta se llevó esas unidades al mismo tiempo).
    function obtenerDisponibles() {
        if (!USAR_API_VENTAS) return mockVentas.disponibles();
        return apiFetch("/ventas/disponibles");
    }

    function enviarVenta(datos) {
        if (!USAR_API_VENTAS) return mockVentas.registrar(datos);
        return apiFetch("/ventas", { method: "POST", body: JSON.stringify(datos) });
    }

    // ===== UTILIDADES =====
    function escribir(elemento, texto, tipo) {
        elemento.textContent = texto;
        elemento.className = "mensaje " + (tipo || "");
    }

    function textoError(error) {
        return error instanceof TypeError ? "No se pudo conectar con el servidor." : error.message;
    }

    function escapar(texto) {
        const div = document.createElement("div");
        div.textContent = texto ?? "";
        return div.innerHTML.replace(/"/g, "&quot;");
    }

    const dinero = numero => "$" + Number(numero).toLocaleString("es-CO");

    const varianteDe = linea => disponibles.find(v => v.varianteId === linea.varianteId);
    const ubicacionDe = linea => varianteDe(linea)?.ubicaciones.find(u => u.ubicacionId === linea.ubicacionId);

    // Pares de esa variante y ubicación que ya están en la venta
    function enVenta(varianteId, ubicacionId) {
        return lineas
            .filter(l => l.varianteId === varianteId && l.ubicacionId === ubicacionId)
            .reduce((suma, l) => suma + l.cantidad, 0);
    }

    // Pares que todavía se pueden agregar de esa variante en esa ubicación
    const libre = (v, u) => u.cantidad - enVenta(v.varianteId, u.ubicacionId);

    const minimoDe = v => v.precioMinimo ?? 0;
    const precioDe = linea => (/^\d+$/.test(linea.precio) ? Number(linea.precio) : NaN);
    const precioValido = (linea, v) => {
        const precio = precioDe(linea);
        return Number.isInteger(precio) && precio > 0 && precio >= minimoDe(v);
    };

    // ===== FORMULARIO: AGREGAR PRODUCTO =====
    const varianteElegida = () => disponibles.find(v => String(v.varianteId) === selVariante.value);
    const ubicacionElegida = v => v?.ubicaciones.find(u => String(u.ubicacionId) === selUbicacion.value);

    function llenarVariantes() {
        const actual = selVariante.value;
        const opciones = disponibles.filter(v => v.ubicaciones.some(u => libre(v, u) > 0));

        selVariante.innerHTML =
            `<option value="">${opciones.length ? "Elige el producto" : "No hay productos con stock"}</option>` +
            opciones.map(v => `<option value="${escapar(String(v.varianteId))}">${escapar(textoVariante(v))} (${escapar(v.referencia)})</option>`).join("");
        selVariante.disabled = opciones.length === 0;
        if (opciones.some(v => String(v.varianteId) === actual)) selVariante.value = actual;
        llenarUbicaciones();
    }

    function llenarUbicaciones() {
        const v = varianteElegida();
        const actual = selUbicacion.value;
        const opciones = v ? v.ubicaciones.filter(u => libre(v, u) > 0) : [];

        selUbicacion.innerHTML =
            `<option value="">${v ? "Elige de dónde sale" : "Elige primero el producto"}</option>` +
            opciones.map(u => `<option value="${escapar(String(u.ubicacionId))}">${escapar(u.ubicacion)} · ${libre(v, u)} pares</option>`).join("");
        selUbicacion.disabled = opciones.length === 0;
        if (opciones.length === 1) selUbicacion.value = String(opciones[0].ubicacionId);
        else if (opciones.some(u => String(u.ubicacionId) === actual)) selUbicacion.value = actual;
        actualizarHint();
    }

    function actualizarHint() {
        const v = varianteElegida();
        const u = ubicacionElegida(v);
        disponibleHint.hidden = !v;
        if (!v) return;
        const precio = v.precioSugerido != null ? `Precio sugerido ${dinero(v.precioSugerido)}` : "Sin precio sugerido";
        const minimo = v.precioMinimo != null ? ` · mínimo ${dinero(v.precioMinimo)}` : "";
        disponibleHint.textContent = u
            ? `Disponible en ${u.ubicacion}: ${libre(v, u)} pares · ${precio}${minimo}`
            : `${precio}${minimo}`;
    }

    selVariante.addEventListener("change", () => {
        llenarUbicaciones();
        escribir(mensajeLinea, "");
    });
    selUbicacion.addEventListener("change", actualizarHint);
    selMetodoPago.addEventListener("change", () => escribir(mensaje, ""));  

    formLinea.addEventListener("submit", evento => {
        evento.preventDefault();
        const v = varianteElegida();
        const u = ubicacionElegida(v);
        const cantidad = leerEntero(inputCantidad);

        if (!v) return escribir(mensajeLinea, "Elige el producto.", "error");
        if (!u) return escribir(mensajeLinea, "Elige de qué ubicación salen los pares.", "error");
        if (!Number.isInteger(cantidad) || cantidad < 1) {
            inputCantidad.focus();
            return escribir(mensajeLinea, "La cantidad debe ser un número entero mayor que 0, sin puntos ni comas.", "error");
        }
        const maximo = libre(v, u);
        if (cantidad > maximo) {
            inputCantidad.focus();
            return escribir(mensajeLinea, `En ${u.ubicacion} solo quedan ${maximo} pares de ${textoVariante(v)}.`, "error");
        }

        // El mismo producto de la misma ubicación se suma en una sola línea
        const existente = lineas.find(l => l.varianteId === v.varianteId && l.ubicacionId === u.ubicacionId);
        if (existente) existente.cantidad += cantidad;
        else lineas.push({
            varianteId: v.varianteId,
            ubicacionId: u.ubicacionId,
            cantidad,
            precio: v.precioSugerido != null ? String(v.precioSugerido) : "",
        });

        inputCantidad.value = "";
        selVariante.value = "";
        escribir(mensajeLinea, "");
        escribir(mensaje, "");
        llenarVariantes();
        dibujarLineas();
    });

    // ===== LA VENTA: LÍNEAS Y TOTAL =====
    function dibujarLineas() {
        tbody.innerHTML = lineas.map((l, i) => {
            const v = varianteDe(l);
            const u = ubicacionDe(l);
            return `<tr data-i="${i}">
                <td>${escapar(textoVariante(v))}<br><small>${escapar(v.referencia)}</small></td>
                <td>${escapar(u.ubicacion)}</td>
                <td>${escapar(String(l.cantidad))}</td>
                <td>
                    <input type="text" inputmode="numeric" maxlength="9" class="precio-linea" data-i="${i}"
                        value="${escapar(l.precio)}" aria-label="Precio unitario de ${escapar(textoVariante(v))}">
                    <br><small class="minimo">${v.precioMinimo != null ? `Mínimo ${dinero(v.precioMinimo)}` : "Sin mínimo definido"}</small>
                </td>
                <td class="subtotal"></td>
                <td><button type="button" class="quitar-linea" data-i="${i}" aria-label="Quitar de la venta">×</button></td>
            </tr>`;
        }).join("");

        textoVacio.hidden = lineas.length > 0;
        actualizarTotales();
    }

    // Actualiza subtotales y total sin volver a dibujar la tabla (así no se pierde el cursor)
    function actualizarTotales() {
        let total = 0;
        let pares = 0;

        lineas.forEach((l, i) => {
            const v = varianteDe(l);
            const precio = precioDe(l);
            const fila = tbody.querySelector(`tr[data-i="${i}"]`);
            if (Number.isFinite(precio)) total += precio * l.cantidad;
            pares += l.cantidad;
            if (fila) {
                fila.querySelector(".subtotal").textContent = Number.isFinite(precio) ? dinero(precio * l.cantidad) : "—";
                fila.querySelector(".precio-linea").classList.toggle("invalido", !precioValido(l, v));
            }
        });

        totalPares.textContent = `${pares} ${pares === 1 ? "par" : "pares"}`;
        totalVenta.textContent = dinero(total);
        botonVenta.disabled = lineas.length === 0;
        if (!selMetodoPago.value) {
    selMetodoPago.focus();
    return escribir(mensaje, "Elige el método de pago.", "error");
}
        return { total, pares };
    }

    tbody.addEventListener("input", evento => {
        const campo = evento.target.closest(".precio-linea");
        if (!campo) return;
        lineas[Number(campo.dataset.i)].precio = campo.value.trim();
        actualizarTotales();
    });

    tbody.addEventListener("click", evento => {
        const boton = evento.target.closest(".quitar-linea");
        if (!boton) return;
        lineas.splice(Number(boton.dataset.i), 1);
        escribir(mensaje, "");
        llenarVariantes();
        dibujarLineas();
    });

    // Solo dígitos: ni en cantidad ni en precios se aceptan puntos ni comas
    const avisoDigitos = () => escribir(mensajeLinea, "Escribe solo números enteros, sin puntos ni comas.", "error");
    restringirADigitos(inputCantidad, avisoDigitos);
    restringirADigitos(tbody, () => escribir(mensaje, "Escribe solo números enteros, sin puntos ni comas.", "error"));

    // ===== REGISTRAR LA VENTA =====
    botonVenta.addEventListener("click", async () => {
        if (lineas.length === 0) return escribir(mensaje, "Agrega al menos un producto a la venta.", "error");

        // El sistema bloquea cualquier precio por debajo del mínimo
        for (const l of lineas) {
            const v = varianteDe(l);
            if (!precioValido(l, v)) {
                const minimo = v.precioMinimo != null ? ` No puede ser menor que ${dinero(v.precioMinimo)}.` : "";
                return escribir(mensaje, `Revisa el precio de ${textoVariante(v)}.${minimo}`, "error");
            }
        }

        const { total, pares } = actualizarTotales();
        if (!confirm(`Vas a registrar una venta de ${miles(pares)} ${pares === 1 ? "par" : "pares"} por ${dinero(total)}. ¿Confirmas?`)) return;

        const datos = {
            metodoPago: selMetodoPago.value,
            lineas: lineas.map(l => ({
                varianteId: l.varianteId,
                ubicacionId: l.ubicacionId,
                cantidad: l.cantidad,
                precioUnitario: precioDe(l),
            })),
        };

        botonVenta.disabled = true; // evita doble clic
        try {
            const venta = await enviarVenta(datos);
            lineas = [];
            selMetodoPago.value = "";
            escribir(mensaje, `Venta #${venta.id} registrada: ${miles(pares)} ${pares === 1 ? "par" : "pares"} por ${dinero(venta.total ?? total)}.`, "ok");
            await cargarDisponibles();
        } catch (error) {
            // 400 o 409: el stock pudo haber cambiado, así que se vuelve a consultar
            escribir(mensaje, textoError(error), "error");
            try { await cargarDisponibles(); } catch (e) { /* el mensaje de arriba ya explica el problema */ }
        } finally {
            botonVenta.disabled = lineas.length === 0;
        }
    });

    // ===== CARGA INICIAL =====
    async function cargarDisponibles() {
        disponibles = await obtenerDisponibles();
        // Si el stock bajó, se ajustan o se quitan las líneas que ya no se pueden vender
        lineas = lineas.filter(l => {
            const u = ubicacionDe(l);
            if (!u) return false;
            l.cantidad = Math.min(l.cantidad, u.cantidad);
            return l.cantidad > 0;
        });
        llenarVariantes();
        dibujarLineas();
    }

    document.addEventListener("DOMContentLoaded", async () => {
        llenarVariantes();
        dibujarLineas();
        try {
            await cargarDisponibles();
        } catch (error) {
            escribir(mensajeLinea, textoError(error), "error");
        }
    });
})();