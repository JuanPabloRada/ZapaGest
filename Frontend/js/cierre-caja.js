// Cierre de caja (versión mínima): resumen de un día, por ubicación. Usa js/formato.js (miles).
(() => {
    // ===== PERMISOS =====
    // Decisión pendiente del PO: quién ve el cierre. Ajústalo aquí.
    const ROLES_VER = ["DUENO", "ADMIN"];
    if (!requerirRol(...ROLES_VER)) {
        document.querySelector(".dashboard").hidden = true;
        return;
    }

    // MOCK: pasa a true cuando exista GET /api/ventas/cierre
    const USAR_API_CIERRE = true;

    // ===== ELEMENTOS DEL HTML =====
    const porId = id => document.getElementById(id);
    const inputFecha = porId("fecha");
    const botonAnterior = porId("anteriorBtn");
    const botonSiguiente = porId("siguienteBtn");
    const botonHoy = porId("hoyBtn");
    const botonImprimir = porId("imprimirBtn");
    const mensaje = porId("mensaje");
    const tbody = document.querySelector("#tablaCierre tbody");
    const nota = porId("notaCierre");
    const tbodyMetodos = document.querySelector("#tablaMetodos tbody");
    const METODOS = { EFECTIVO: "Efectivo", TRANSFERENCIA: "Transferencia", TARJETA: "Tarjeta" };
    const textoVacio = porId("vacio");

    let ubicaciones = [];
    let numeroCarga = 0; // ignora respuestas viejas

    const sesion = obtenerUsuarioSesion();
    const ubicacionFija = sesion?.rol !== "DUENO" ? sesion?.ubicacionId : null; // quien no es Dueño ve solo la suya

    // ===== ACCESO A DATOS =====
    // GET /api/ventas/cierre?fecha=YYYY-MM-DD&ubicacionId=
    //   → { cantidadVentas, pares, total, porMetodo: [{ metodoPago, cantidadVentas, total }] }
    //   porMetodo con ubicacionId reparte por el subtotal de las líneas de esa ubicación. Si falta, se oculta ese bloque.
    //   Con ubicacionId: suma solo las líneas que salieron de esa ubicación.
    //   Sin ubicacionId: todo el día (cada venta se cuenta una sola vez).
    // La pantalla hace una llamada por ubicación más una general. Sin vendedor, sin cliente, sin costos.
    // El backend debe limitar a la ubicación del usuario si no es Dueño.
    const apiUbicaciones = () => USAR_API_CIERRE ? apiFetch("/ubicaciones") : Promise.resolve(MOCK.ubicaciones);
    // El backend responde { ventas, pares, total, devuelto, neto, ubicaciones:[...] }: se adapta a lo que dibuja esta pantalla
    const apiCierre = p => USAR_API_CIERRE
        ? apiFetch(`/ventas/cierre?${new URLSearchParams(p)}`).then(c => ({ cantidadVentas: c.ventas, pares: c.pares,
            total: c.total, devuelto: c.devuelto, neto: c.neto, porMetodo: c.porMetodo }))
        : Promise.resolve(MOCK.cierre(p));

    // ===== UTILIDADES =====
    const dinero = n => "$" + miles(n);
    const aISO = d => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
    const desdeISO = texto => { const [a, m, d] = texto.split("-").map(Number); return new Date(a, m - 1, d); };
    const textoError = e => e instanceof TypeError ? "No se pudo conectar con el servidor." : e.message;
    const escapar = t => { const d = document.createElement("div"); d.textContent = t ?? ""; return d.innerHTML; };

    function moverDia(delta) {
        const d = desdeISO(inputFecha.value);
        d.setDate(d.getDate() + delta);
        inputFecha.value = aISO(d);
        cargar();
    }

    // ===== PANTALLA =====
    function dibujar(general, filas) {
        porId("tituloCierre").textContent = `Cierre de caja · ${inputFecha.value}`;

        tbody.innerHTML = filas.map(({ ubicacion, datos }) => `<tr class="${datos.cantidadVentas === 0 ? "sin-ventas" : ""}">
            <td>${escapar(ubicacion.nombre)}</td>
            <td class="num">${miles(datos.cantidadVentas)}</td>
            <td class="num">${miles(datos.pares)}</td>
            <td class="num"><strong>${dinero(datos.total)}</strong></td>
        </tr>`).join("") + `<tr class="fila-total">
            <td>Total</td>
            <td class="num">${miles(general.cantidadVentas)}</td>
            <td class="num">${miles(general.pares)}</td>
            <td class="num">${dinero(general.total)}</td>
        </tr>`;

        const bloque = porId("bloqueMetodos");
        bloque.hidden = !Array.isArray(general.porMetodo);
        if (!bloque.hidden) {
            tbodyMetodos.innerHTML = Object.keys(METODOS).map(clave => {
                const m = general.porMetodo.find(x => x.metodoPago === clave) ?? { cantidadVentas: 0, total: 0 };
                return `<tr class="${m.cantidadVentas === 0 ? "sin-ventas" : ""}"><td><span class="punto punto-${clave.toLowerCase()}"></span>${METODOS[clave]}</td>
                    <td class="num">${miles(m.cantidadVentas)}</td><td class="num"><strong>${dinero(m.total)}</strong></td></tr>`;
            }).join("");
        }

        // Una venta con pares de varias ubicaciones cuenta en cada una; el total del día la cuenta una sola vez
        const sumaVentas = filas.reduce((s, f) => s + f.datos.cantidadVentas, 0);
        nota.hidden = sumaVentas === general.cantidadVentas;
        nota.textContent = "Una venta con pares de varias ubicaciones aparece en cada una; en el total del día se cuenta una sola vez.";
        // Devoluciones del día (dinero que salió de caja) y neto
        if (Number(general.devuelto) > 0) {
            tbody.insertAdjacentHTML("beforeend", `<tr><td>Devoluciones</td><td></td><td></td><td class="num">- ${dinero(general.devuelto)}</td></tr>
                <tr class="fila-total"><td>Neto en caja</td><td></td><td></td><td class="num">${dinero(general.neto)}</td></tr>`);
        }
    }

    function limpiar() {
        tbody.innerHTML = "";
        tbodyMetodos.innerHTML = "";
        nota.hidden = true;
    }

    async function cargar() {
        if (!inputFecha.value) return;
        const mia = ++numeroCarga;
        mensaje.textContent = "";
        botonSiguiente.disabled = inputFecha.value >= aISO(new Date());

        const lista = ubicacionFija ? ubicaciones.filter(u => String(u.id) === String(ubicacionFija)) : ubicaciones;
        textoVacio.hidden = lista.length > 0;

        try {
            const parametrosGeneral = { fecha: inputFecha.value };
            if (ubicacionFija) parametrosGeneral.ubicacionId = ubicacionFija;
            const [general, ...porUbicacion] = await Promise.all([
                apiCierre(parametrosGeneral),
                ...lista.map(u => apiCierre({ fecha: inputFecha.value, ubicacionId: u.id })),
            ]);
            if (mia !== numeroCarga) return;
            dibujar(general, lista.map((ubicacion, i) => ({ ubicacion, datos: porUbicacion[i] })));
        } catch (error) {
            if (mia !== numeroCarga) return;
            limpiar();
            mensaje.textContent = textoError(error);
            mensaje.className = "mensaje error";
        }
    }

    // ===== EVENTOS =====
    inputFecha.addEventListener("change", cargar);
    botonAnterior.addEventListener("click", () => moverDia(-1));
    botonSiguiente.addEventListener("click", () => moverDia(1));
    botonHoy.addEventListener("click", () => { inputFecha.value = aISO(new Date()); cargar(); });
    botonImprimir.addEventListener("click", () => window.print());

    // Quién y cuándo imprime (también si se imprime con Ctrl+P)
    window.addEventListener("beforeprint", () => {
        porId("fechaImpresion").textContent = `Impreso el ${new Date().toLocaleString("es-CO", { dateStyle: "long", timeStyle: "short" })}`;
    });

    document.addEventListener("DOMContentLoaded", async () => {
        inputFecha.max = inputFecha.value = aISO(new Date());
        const ETIQUETAS = { DUENO: "Dueño", ADMIN: "Administrador", VENDEDOR: "Vendedor" };
        porId("responsable").textContent = `Responsable: ${sesion?.nombre ?? ""} (${ETIQUETAS[sesion?.rol] ?? sesion?.rol ?? ""})`;
        try {
            ubicaciones = (await apiUbicaciones()).filter(u => u.activa !== false);
        } catch (error) {
            mensaje.textContent = textoError(error);
            mensaje.className = "mensaje error";
        }
        cargar();
    });

    // ===== DATOS DE EJEMPLO (solo mientras USAR_API_CIERRE sea false) =====
    // Cifras inventadas pero estables para cada día y ubicación.
    const MOCK = (() => {
        const ubicaciones = [{ id: 1, nombre: "Bodega 1" }, { id: 2, nombre: "Local Centro" }, { id: 3, nombre: "Local Norte" }];
        const semilla = texto => [...texto].reduce((s, c) => s + c.charCodeAt(0), 0);
        const deUbicacion = (fecha, id) => {
            const s = semilla(fecha + id);
            const cantidadVentas = s % 6;
            const pares = cantidadVentas ? cantidadVentas * 2 + (s % 3) : 0;
            return { cantidadVentas, pares, total: pares * (95000 + (s % 4) * 10000) };
        };
        // Reparte el día entre los métodos de pago (50 % efectivo, 30 % transferencia, el resto tarjeta)
        const conMetodos = d => {
            const redondo = n => Math.round(n / 1000) * 1000;
            const efectivo = redondo(d.total * 0.5), transferencia = redondo(d.total * 0.3);
            const v1 = Math.floor(d.cantidadVentas / 2), v2 = Math.floor(d.cantidadVentas / 3);
            return { ...d, porMetodo: [
                { metodoPago: "EFECTIVO", cantidadVentas: v1, total: efectivo },
                { metodoPago: "TRANSFERENCIA", cantidadVentas: v2, total: transferencia },
                { metodoPago: "TARJETA", cantidadVentas: d.cantidadVentas - v1 - v2, total: d.total - efectivo - transferencia },
            ] };
        };
        return {
            ubicaciones,
            cierre: p => {
                if (p.ubicacionId) return conMetodos(deUbicacion(p.fecha, p.ubicacionId));
                const todas = ubicaciones.map(u => deUbicacion(p.fecha, u.id));
                const suma = campo => todas.reduce((s, d) => s + d[campo], 0);
                return conMetodos({ cantidadVentas: suma("cantidadVentas") - Math.floor(suma("cantidadVentas") / 4), pares: suma("pares"), total: suma("total") });
            },
        };
    })();
})();