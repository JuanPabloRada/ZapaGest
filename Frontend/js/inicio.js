// Resumen de la página de Inicio (dashboard.html).
// Nota: js/dashboard.js es el comportamiento común del menú; este archivo es solo de los datos del resumen.
// Cargar después de api.js:  <script src="js/inicio.js"></script>
(() => {
    // Contrato propuesto (a acordar con el backend):
    //   GET /api/dashboard/resumen → {
    //     totalPares: 1840,                                   // pares en todas las ubicaciones
    //     ventasMes:  { total: 5400000, cantidad: 31 },       // mes calendario actual
    //     stockBajo:  7, umbralStockBajo: 5,                  // variantes con 1..umbral pares
    //     ventasSemana: [{ fecha: "2026-12-01", total: 0, pares: 0 }, ...],  // últimos 7 días, con ceros
    //     masVendidos: [{ marca, modelo, referencia, pares }]                // top 5 del mes, por modelo
    //   }
    // Sin costos ni ganancias. Si el rol no puede ver montos, el backend omite ventasMes y ventasSemana
    // y la pantalla muestra "—".

    const porId = id => document.getElementById(id);
    if (!porId("totalProductos")) return; // otra página

    const dinero = n => "$" + Number(n).toLocaleString("es-CO");
    const miles = n => Number(n).toLocaleString("es-CO");

    function escapar(texto) {
        const div = document.createElement("div");
        div.textContent = texto ?? "";
        return div.innerHTML;
    }

    function dibujarSemana(dias) {
        const contenedor = porId("ventasSemana");
        if (!Array.isArray(dias)) {
            contenedor.textContent = "Tu rol no ve los montos de ventas.";
            return;
        }
        const maximo = Math.max(1, ...dias.map(d => Number(d.total) || 0));
        const total = dias.reduce((suma, d) => suma + (Number(d.total) || 0), 0);

        contenedor.innerHTML =
            `<p><strong>${dinero(total)}</strong> <small>en los últimos 7 días</small></p>` +
            `<div style="display:flex;align-items:flex-end;gap:8px;height:140px;">` +
            dias.map(d => {
                const alto = Math.round(((Number(d.total) || 0) / maximo) * 100);
                const dia = new Date(d.fecha + "T00:00:00").toLocaleDateString("es-CO", { weekday: "short" });
                return `<div style="flex:1;display:flex;flex-direction:column;align-items:center;justify-content:flex-end;height:100%;"
                        title="${escapar(dinero(d.total))} · ${escapar(miles(d.pares ?? 0))} pares">
                    <div style="width:100%;height:${Math.max(alto, 2)}%;background:currentColor;opacity:.7;border-radius:4px 4px 0 0;"></div>
                    <small>${escapar(dia)}</small></div>`;
            }).join("") + `</div>`;
    }

    function dibujarMasVendidos(lista) {
        const ul = porId("productosVendidos");
        if (!Array.isArray(lista) || lista.length === 0) {
            ul.innerHTML = "<li><span>Aún no hay ventas este mes.</span></li>";
            return;
        }
        ul.innerHTML = lista.map(p => {
            const nombre = [p.marca, p.modelo].filter(Boolean).join(" ");
            return `<li><span>${escapar(nombre)} <small>(${escapar(p.referencia)})</small></span>
                <strong>${escapar(miles(p.pares))}</strong></li>`;
        }).join("");
    }

    async function cargarResumen() {
        try {
            const r = await apiFetch("/dashboard/resumen");
            porId("totalProductos").textContent = r.totalPares != null ? miles(r.totalPares) : "—";
            porId("ventasMes").textContent = r.ventasMes ? dinero(r.ventasMes.total) : "—";
            porId("stockBajo").textContent = r.stockBajo != null ? miles(r.stockBajo) : "—";
            dibujarSemana(r.ventasSemana);
            dibujarMasVendidos(r.masVendidos);
        } catch (error) {
            for (const id of ["totalProductos", "ventasMes", "stockBajo"]) porId(id).textContent = "—";
            porId("ventasSemana").textContent =
                error instanceof TypeError ? "No se pudo conectar con el servidor." : error.message;
            porId("productosVendidos").innerHTML = "";
        }
    }

    document.addEventListener("DOMContentLoaded", cargarResumen);
})();