// fetch-stitch.js
import fs from 'fs';

// Solo para Node.js. Nunca exponer el token en variables VITE_*.
const PROJECT_ID = process.env.STITCH_PROJECT_ID;
const API_TOKEN = process.env.STITCH_API_TOKEN;
if (!PROJECT_ID || !API_TOKEN) {
    throw new Error('Configura STITCH_PROJECT_ID y STITCH_API_TOKEN antes de ejecutar el script.');
}

const STITCH_API_URL = `https://stitch.googleapis.com/v1/projects/${encodeURIComponent(PROJECT_ID)}/screens`;

async function getStitchScreens() {
    try {
        console.log(`Conectando a Stitch para el proyecto: ${PROJECT_ID}...`);

        const response = await fetch(STITCH_API_URL, {
            method: 'GET',
            headers: {
                'Authorization': `Bearer ${API_TOKEN}`,
                'Content-Type': 'application/json'
            }
        });

        // Si la respuesta no es 200-299, capturamos el texto del error
        if (!response.ok) {
            const errorText = await response.text();
            console.error(`\n❌ Error de la API de Google (Status ${response.status}):`);
            console.error(errorText);
            return;
        }

        const data = await response.json();

        fs.writeFileSync('./stitch-design.json', JSON.stringify(data, null, 2));
        console.log("\n✨ ¡Éxito! Pantallas de Stitch guardadas en stitch-design.json");

    } catch (error) {
        console.error("\n💥 Error inesperado en el script:", error.message);
    }
}

getStitchScreens();
