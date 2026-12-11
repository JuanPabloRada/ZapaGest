// MOCK de ventas: datos de prueba en el navegador (sessionStorage).
// Se borra junto con su <script> cuando existan GET /api/ventas/disponibles y POST /api/ventas.
// Aplica las mismas reglas que debe aplicar el backend: stock suficiente, precio >= mínimo
// y todo o nada (si una línea falla, no se descuenta nada).
const mockVentas = (() => {
    const CLAVE = "mock_ventas";

    const UBICACIONES = { 1: "Bodega 1", 2: "Local Centro", 3: "Local Norte" };

    const VARIANTES = [
        { varianteId: 1, referencia: "AF1-001", marca: "Nike", modelo: "Air Force 1", color: "Blanco", talla: "37", calidad: "AAA",
          precioSugerido: 190000, precioMinimo: 160000, stock: { 1: 24, 2: 6 } },
        { varianteId: 2, referencia: "AF1-001", marca: "Nike", modelo: "Air Force 1", color: "Negro", talla: "40", calidad: "Original",
          precioSugerido: 380000, precioMinimo: 330000, stock: { 1: 12 } },
        { varianteId: 3, referencia: "SAM-002", marca: "Adidas", modelo: "Samba", color: "Blanco", talla: "39", calidad: "1.1",
          precioSugerido: 140000, precioMinimo: 110000, stock: { 2: 8, 3: 3 } },
        // Una sola unidad: sirve para probar "venta sin stock suficiente"
        { varianteId: 4, referencia: "SAM-002", marca: "Adidas", modelo: "Samba", color: "Negro", talla: "41", calidad: "AAA",
          precioSugerido: 170000, precioMinimo: 140000, stock: { 3: 1 } },
    ];

    function cargar() {
        try {
            const guardado = JSON.parse(sessionStorage.getItem(CLAVE));
            if (guardado && guardado.stock) return guardado;
        } catch (e) { /* si no se puede leer, se empieza de cero */ }
        const stock = {};
        VARIANTES.forEach(v => { stock[v.varianteId] = { ...v.stock }; });
        return { stock, siguienteId: 1 };
    }

    let datos = cargar();
    const guardar = () => { try { sessionStorage.setItem(CLAVE, JSON.stringify(datos)); } catch (e) { /* sin persistencia */ } };
    const esperar = () => new Promise(resolver => setTimeout(resolver, 150));
    const dinero = n => "$" + Number(n).toLocaleString("es-CO");

    return {
        // Solo variantes que existen y tienen stock, con el stock de cada ubicación
        async disponibles() {
            await esperar();
            return VARIANTES
                .map(v => ({
                    varianteId: v.varianteId,
                    referencia: v.referencia,
                    marca: v.marca,
                    modelo: v.modelo,
                    color: v.color,
                    talla: v.talla,
                    calidad: v.calidad,
                    precioSugerido: v.precioSugerido,
                    precioMinimo: v.precioMinimo,
                    ubicaciones: Object.entries(datos.stock[v.varianteId])
                        .filter(([, cantidad]) => cantidad > 0)
                        .map(([ubicacionId, cantidad]) => ({
                            ubicacionId: Number(ubicacionId),
                            ubicacion: UBICACIONES[ubicacionId],
                            cantidad,
                        })),
                }))
                .filter(v => v.ubicaciones.length > 0);
        },

        // pedido = { lineas: [{ varianteId, ubicacionId, cantidad, precioUnitario }] }
        async registrar(pedido) {
            await esperar();
            if (!pedido.lineas || pedido.lineas.length === 0) throw new Error("La venta no tiene productos.");

            // 1) Se valida todo primero (todo o nada)
            const pedidoPorStock = {};
            let total = 0;
            for (const l of pedido.lineas) {
                const v = VARIANTES.find(x => x.varianteId === l.varianteId);
                if (!v) throw new Error("Uno de los productos ya no existe.");
                if (!Number.isInteger(l.cantidad) || l.cantidad < 1) throw new Error("La cantidad debe ser un entero mayor que 0.");
                if (!Number.isInteger(l.precioUnitario) || l.precioUnitario < v.precioMinimo) {
                    throw new Error(`El precio de ${v.marca} ${v.modelo} ${v.color} ${v.talla} no puede ser menor que el mínimo (${dinero(v.precioMinimo)}).`);
                }
                const clave = `${l.varianteId}-${l.ubicacionId}`;
                pedidoPorStock[clave] = (pedidoPorStock[clave] ?? 0) + l.cantidad;
                const disponible = datos.stock[l.varianteId][l.ubicacionId] ?? 0;
                if (pedidoPorStock[clave] > disponible) {
                    throw new Error(`No hay suficientes pares de ${v.marca} ${v.modelo} ${v.color} ${v.talla} en ${UBICACIONES[l.ubicacionId]}: quedan ${disponible}.`);
                }
                total += l.cantidad * l.precioUnitario;
            }

            // 2) Recién ahí se descuenta el stock
            for (const l of pedido.lineas) datos.stock[l.varianteId][l.ubicacionId] -= l.cantidad;

            const venta = { id: datos.siguienteId++, fecha: new Date().toISOString(), total, lineas: pedido.lineas };
            guardar();
            return venta;
        },
    };
})();