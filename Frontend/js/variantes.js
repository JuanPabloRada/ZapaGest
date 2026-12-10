// HU-12 y HU-13: el Dueño edita costo, precio mínimo y sugerido de cada variante
const panelVariantes = document.getElementById("panelVariantes");
const filasVariantes = document.getElementById("filasVariantes");
const mensajeVariantes = document.getElementById("mensajeVariantes");

function avisar(texto, tipo) {
    mensajeVariantes.textContent = texto;
    mensajeVariantes.className = "mensaje " + (tipo || "");
}

tbodyModelos.addEventListener("click", async e => {
    const boton = e.target.closest("[data-variantes]");
    if (!boton) return;
    const modelo = modelos.find(m => String(m.id) === boton.dataset.variantes);
    document.getElementById("tituloVariantes").textContent = `Precios por variante: ${modelo.marca ?? ""} ${modelo.nombre} (${modelo.referencia})`;
    panelVariantes.hidden = false;
    filasVariantes.innerHTML = "";
    avisar("Cargando...");
    try {
        const lista = await apiFetch(`/variantes?referencia=${modelo.id}`);
        const campo = (nombre, valor) => `<td><input type="number" min="0" step="0.01" name="${nombre}" value="${valor ?? ""}" aria-label="${nombre}"></td>`;
        filasVariantes.innerHTML = lista.map(v => `<tr data-id="${v.varianteId}">
            <td>${escapar(v.color)} · ${escapar(v.talla)} · ${escapar(v.calidad)}</td>
            ${campo("costo", v.costo)}${campo("precioMinimo", v.precioMinimo)}${campo("precioSugerido", v.precioSugerido)}
            <td><button type="button" class="btn-azul">Guardar</button></td></tr>`).join("");
        avisar(lista.length ? "" : "Este modelo aún no tiene variantes: se crean con el primer ingreso de mercancía.");
        panelVariantes.scrollIntoView({ behavior: "smooth" });
    } catch (error) {
        avisar(error.message, "error");
    }
});

filasVariantes.addEventListener("click", async e => {
    const boton = e.target.closest("button");
    if (!boton) return;
    const fila = boton.closest("tr");
    const datos = {};
    for (const input of fila.querySelectorAll("input")) {
        if (input.value === "" || Number(input.value) < 0) {
            avisar("Completa los tres valores con números que no sean negativos.", "error");
            return;
        }
        datos[input.name] = Number(input.value);
    }
    boton.disabled = true;
    try {
        await apiFetch(`/variantes/${fila.dataset.id}/precios`, { method: "PUT", body: JSON.stringify(datos) });
        avisar("Precios guardados.", "exito");
    } catch (error) {
        avisar(error.message, "error");
    } finally {
        boton.disabled = false;
    }
});
