# Modelo de Vuelo y Documentación Técnica — Vertil Flight (X_plane)

## 1. Arquitectura Modular
- `com.example.data`:
  - `HaitiGeography`: Coordenadas verificables de 8 aeropuertos/aeródromos de Haití (`MTPP`, `MTCH`, `MTJA`, `MTCA`, `MTJE`, `MTPX`, `GONA`, `HIN`), contorno Natural Earth 1:50m (dominio público), proyección métrica en plano tangente centrada en `(19.0° N, -73.0° W)` y modelo de elevación del terreno con aplanado suave en pistas.
  - `AircraftCatalog`: 4 aeronaves distintas con masa, área alar, empuje máximo, velocidades de pérdida/crucero/máxima, polar de arrastre, capacidad de combustible, escalado métrico y corrección verificada de orientación de nariz (`0°` para Cessna 172, `180°` para Twin Prop, Regional Jet y A320).
  - `MissionCatalog`: 7 misiones estructuradas (entrenamiento de despegue/aterrizaje, pasajeros, carga, navegación por puntos, salto corto, regional) + constructor de rutas libres entre cualquiera de las 8 pistas.
  - `PilotPreferencesRepository`: Persistencia en `DataStore<Preferences>` (calidad gráfica, sensibilidad, eje invertido, volumen, estadísticas y XP).
- `com.example.simulation`:
  - `FlightSimulation`: Paso fijo determinista `FIXED_DT = 1/60s` desacoplado del FPS de renderizado.
- `com.example.graphics`:
  - `GlbMesh`: Cargador glTF 2.0 GLB con VBO/IBO en GPU, cálculo de AABB (`minY`), zero-alloc por frame y submuestreo de texturas (`512/1024/2048 px`) según perfil gráfico.
  - `WorldTerrainRenderer`: Cúpula celeste atmosférica, Mar Caribe, malla de terreno acoplada a grilla y nubes volumétricas ligeras.
  - `AirportSceneryRenderer`: Pistas orientadas a rumbo magnético real, luces PAPI dinámicas de senda de planeo, terminales, torres de control, palmeras y portales 3D de puntos de referencia.
  - `FlightRenderer`: 5 cámaras (`PERSECUCIÓN`, `EXTERIOR`, `LATERAL`, `SUPERIOR`, `CABINA`) + inspección orbital en hangar, hélices animadas, luces de navegación y sombra de contacto.
- `com.example.audio`:
  - `FlightAudioEngine`: Síntesis PCM en tiempo real por categoría de motor, viento aerodinámico, rodadura en pista, tren/flaps, toque y alertas.

## 2. Aproximaciones Físicas del Modelo de Vuelo
Este simulador implementa un modelo aerodinámico híbrido de 3 grados de libertad + dinámica rotacional desacoplada (no certificado para entrenamiento real):
1. **Atmósfera exponencial**: $\rho(h) = 1.225 \cdot e^{-h / 8500}$ kg/m³, diferenciando velocidad verdadera (TAS) de velocidad indicada (IAS = $\text{TAS}\sqrt{\rho/\rho_0}$).
2. **Sustentación con pérdida por ángulo de ataque**: $C_L(\alpha) = C_{L0} + \Delta C_{L,\text{flaps}} + 4.9\alpha$ hasta $\alpha_{\text{stall}} \approx 15.5^\circ$, con caída post-pérdida y tendencia de cabeceo abajo.
3. **Resistencia polar parabólica**: $C_D = C_{D0} + k C_L^2 + \Delta C_{D,\text{flaps}} + \Delta C_{D,\text{gear}}$, más rozamiento de rodadura y frenado en pista.
4. **Giro coordinado y viento**: Tasa de viraje $g \tan(\phi)/V$ más autoridad de timón (`rudderYawInput`), y vector de viento alisio constante (`10 kt @ 075°`) que afecta velocidad sobre el suelo (GS) y deriva.
