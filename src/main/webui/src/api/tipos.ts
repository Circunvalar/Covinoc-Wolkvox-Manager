// Datos que devuelve el servidor (los mismos registros de Java en com.covinoc.wolkvox).
// Las fechas llegan como texto ISO sin zona, en la hora local de la operación.

export type Division = 'ASSET' | 'ACTIVITY' | 'SEP';
export const DIVISIONES: Division[] = ['ASSET', 'ACTIVITY', 'SEP'];

export type EstadoReporte = 'EXITO' | 'EXITO_CON_ADVERTENCIAS' | 'PARCIAL' | 'ERROR' | 'OMITIDO';
export type OrigenPlanta = 'ARCHIVO' | 'BASE_DATOS';

export interface Sesion {
  loginActivo: boolean;
  usuario: string | null;
  nombre: string;
  urlSalir: string | null;
  loginLocal: boolean;
  rol: string | null;
  esAdmin: boolean;
  maestro: boolean;
  debeCambiarClave: boolean;
}

export interface Operacion {
  id: number;
  nombre: string;
  division: Division | null;
  vehiculo: string | null;
  activa: boolean;
  periodicidadMinutos: number;
  servidorWolkvox: string;
  tokenOculto: string;
  tieneWebhook: boolean;
  webhookOculto: string | null;
  enviarTeams: boolean;
  incluirTodosLosAgentes: boolean;
  coordinadorDefectoNombre: string | null;
  coordinadorDefectoCorreo: string | null;
  proximoReporte: string | null;
  ultimoReporte: { id: number; estado: EstadoReporte; inicio: string; alertas: number; motivoError: string | null } | null;
  reglasActivas: number;
  agentesPlanta: number;
  plantaCargadoEn: string | null;
  plantaOrigen: OrigenPlanta;
  skillsSeleccionadas: string[];
  perfilActivo: string | null;
  campanas: { total: number; exportadasHoy: number };
  carguesHoy: number;
  actualizadaEn: string | null;
  actualizadaPor: string | null;
  version: number;
}

/** Lo que se envía al crear o actualizar una operación. Token y webhook vacíos = no cambiar. */
export interface DatosOperacion {
  nombre: string;
  division: string;
  vehiculo: string;
  servidorWolkvox: string;
  token: string;
  webhookTeams: string;
  quitarWebhook?: boolean;
  periodicidadMinutos: number;
  activa: boolean;
  enviarTeams: boolean;
  incluirTodosLosAgentes: boolean;
  coordinadorDefectoNombre?: string | null;
  coordinadorDefectoCorreo?: string | null;
  version?: number;
}

export interface ResultadoConexion {
  ok: boolean;
  agentes: number;
  estados: string[];
  mensaje: string;
}

export interface ResultadoReporte {
  reporteId: number | null;
  operacionId: number;
  operacion: string;
  origen: 'MANUAL' | 'AUTOMATICO';
  solicitadoPor: string | null;
  inicio: string;
  duracionMs: number;
  estado: EstadoReporte;
  agentes: number;
  alertas: number;
  excelNombre: string | null;
  notificaciones: string[];
  problemas: string[];
  advertencias: string[];
  motivoError: string | null;
}

export interface ResumenDia {
  fecha: string;
  alertas: number;
  agentes: number;
  cortes: number;
  porSkill: { skill: string; alertas: number; agentes: number }[];
}

// ---- Campañas y exportes ----
export type ResultadoExporte = 'COMPLETO' | 'INCOMPLETO' | 'ERROR';

export interface Exporte {
  campaignId: string;
  nombreCampana: string;
  archivo: string | null;
  usuario: string;
  fechaHora: string;
  registros: number | null;
  totalWolkvox: number | null;
  resultado: ResultadoExporte;
  mensaje: string | null;
}

export interface Campana {
  id: number;
  campaignId: string;
  nombre: string;
  tipo: string;
  tipoWolkvox: string | null;
  skillId: string | null;
  agregadaPor: string;
  agregadaEn: string;
  exporteHoy: Exporte | null;
  tipoMarcacion: string;
  activaHoy: boolean;
}

export interface CampanaWolkvox {
  campaignId: string;
  nombre: string;
  tipoWolkvox: string | null;
  estado: string | null;
  registros: string | null;
  skillId: string | null;
  ultimoUso: string | null;
}

/** Resumen de cada campaña en "Exportar todas" (cabecera X-Exporte-Resumen). */
export interface ResultadoCampanaExporte {
  campaignId: string;
  nombreCampana: string;
  archivo: string | null;
  registros: number | null;
  totalWolkvox: number | null;
  resultado: ResultadoExporte;
  mensaje: string | null;
}

// ---- Planta activa ----
export interface FilaPlanta {
  idAgente: string;
  nombreAgente: string | null;
  coordinador: string;
  correoCoordinador: string | null;
  skills: string | null;
}

export interface ColumnasPlanta {
  idAgente: string;
  nombreAgente: string;
  coordinador: string;
  correoCoordinador: string;
  skills: string;
}

export interface EstadoPlanta {
  origen: OrigenPlanta;
  baseDatos: { configurada: boolean; faltantes: string[] };
  archivo: string | null;
  cargadoEn: string | null;
  agentes: number;
  coordinadores: number;
  agentesConSkills: number;
  advertencias: string[];
  columnas: ColumnasPlanta;
  hoja: string | null;
  muestra: FilaPlanta[];
}

export interface PruebaBaseDatos {
  exito: boolean;
  mensaje: string;
  agentes: number;
  muestra: FilaPlanta[];
}

export interface InfoDivisiones {
  baseConfigurada: boolean;
  faltantes: string[];
}

// ---- Skills ----
export interface Skill {
  nombre: string;
  seleccionada: boolean;
  registrada: boolean;
  agentesPlanta: number;
  agentesWolkvox: number;
  registradaEn: string | null;
  registradaPor: string | null;
}

export interface EstadoSkills {
  skills: Skill[];
  seleccionadas: string[];
  consultaPorAgente: boolean;
  consultaPorSkill: boolean;
  campoTiempoReal: string;
  agentesPlanta: number;
  agentesConSkills: number;
  avisos: string[];
}

export interface ResultadoBusquedaSkill {
  skill: string;
  encontrada: boolean;
  guardada: boolean;
  agentesWolkvox: number;
  agentesPlanta: number;
  avisos: string[];
  estado: EstadoSkills;
}

export interface ResultadoMapeoSkills {
  agentesConsultados: number;
  agentesConSkills: number;
  skillsEncontradas: number;
  errores: string[];
  estado: EstadoSkills;
}

// ---- Reglas ----
export interface Regla {
  nombre: string;
  minutos: number;
  activa: boolean;
  notas: string | null;
}

export interface ReglasOperacion {
  estados: Regla[];
  metricas: Regla[];
  estadosVistos: string[];
  advertencias: string[];
}

// ---- Perfiles ----
export interface Perfil {
  numero: number;
  nombre: string;
  configurado: boolean;
  activo: boolean;
  reglasEstados: number;
  reglasMetricas: number;
  reglasActivas: number;
  skills: string[];
  enviarTeams: boolean;
  actualizadoEn: string | null;
  actualizadoPor: string | null;
}

export interface PerfilesOperacion {
  perfiles: Perfil[];
  activo: number | null;
}

// ---- Tarjeta de Teams ----
export type ColorTexto = 'DEFAULT' | 'ACCENT' | 'GOOD' | 'WARNING' | 'ATTENTION';

export interface ColumnaTarjeta {
  campo: string;
  titulo: string;
  visible: boolean;
}

export interface PlantillaTarjeta {
  modo: 'VISUAL' | 'AVANZADO';
  titulo: string;
  colorTitulo: ColorTexto;
  subtitulo: string;
  mensaje: string;
  agruparPorCoordinador: boolean;
  encabezadoGrupo: string;
  textoSinCoordinador: string;
  columnas: ColumnaTarjeta[];
  resaltarExceso: boolean;
  maxFilas: number;
  piePagina: string;
  jsonAvanzado: string | null;
  tituloDesconexiones: string;
  lineaDesconexion: string;
  tituloSoloDesconexiones: string;
  maxDesconexiones: number;
  textoMasDesconexiones: string;
}

export interface AyudaTarjeta {
  variables: Record<string, string>;
  variablesGrupo: Record<string, string>;
  variablesAlerta: Record<string, string>;
  variablesDesconexion: Record<string, string>;
  campos: { campo: string; variable: string; tituloPorDefecto: string }[];
  colores: ColorTexto[];
  porDefecto: PlantillaTarjeta;
}

export interface VistaPreviaTarjeta {
  tarjeta: unknown;
  advertencias: string[];
  bytes: number;
  filasMostradas: number;
}

// ---- Configuración general ----
export interface Info {
  version: string;
  zonaHoraria: string;
  horaServidor: string;
}

export interface Coordinador {
  nombre: string;
  correo: string | null;
  division: string | null;
  vehiculos: string[];
  agentes: number;
  enBase: boolean;
}

export interface ListaCoordinadores {
  baseConfigurada: boolean;
  archivo: string;
  coordinadores: Coordinador[];
  sinCorreo: number;
  errores: string[];
}

export interface TotalReporte {
  nombre: string;
  alertas: number;
  agentes: number;
}

export interface ReporteDivision {
  division: Division;
  desde: string;
  hasta: string;
  campanas: number;
  alertas: number;
  agentes: number;
  porCampana: TotalReporte[];
  porCoordinador: TotalReporte[];
  porEstado: TotalReporte[];
  porDia: TotalReporte[];
}

// ---- Usuarios ----
export type Rol = 'ADMIN' | 'OPERADOR';

export interface Usuario {
  usuario: string;
  nombre: string;
  rol: Rol;
  activo: boolean;
  maestro: boolean;
  debeCambiarClave: boolean;
  creadoEn: string | null;
  creadoPor: string | null;
  ultimoIngreso: string | null;
}

// ---- Excepciones del día y desconexiones ----
export type TipoExcepcion = 'AMPLIAR_LIMITE' | 'EXCLUIR_REGLA' | 'EXCLUIR_TIEMPOS' | 'EXCLUIR_DESCONEXIONES';

export interface Excepcion {
  id: number;
  agenteId: string;
  agenteNombre: string | null;
  tipo: TipoExcepcion;
  regla: string | null;
  nuevoLimiteSeg: number | null;
  motivo: string;
  creadaPor: string;
  creadaEn: string;
  activa: boolean;
  desactivadaPor: string | null;
  desactivadaEn: string | null;
  desconexionId: number | null;
}

export interface NuevaExcepcion {
  agenteId: string;
  agenteNombre: string | null;
  tipo: TipoExcepcion | null;
  regla: string | null;
  nuevoLimiteMinutos: number | null;
  motivo: string;
}

export interface AgenteDelDia {
  agenteId: string;
  nombre: string;
  documento: string | null;
}

export type EstadoDesconexion = 'PENDIENTE' | 'APROBADA' | 'DENEGADA';

export interface Desconexion {
  id: number;
  operacionId: number;
  operacion: string;
  agenteId: string;
  agenteNombre: string | null;
  coordinador: string | null;
  desde: string;
  minutos: number;
  estado: EstadoDesconexion;
  decididaPor: string | null;
  decididaEn: string | null;
  motivo: string | null;
}

/** Avance de campañas preview. */
export type ModoAvance = 'DETECTAR' | 'ASIGNADA' | 'FREE';

export interface CampanaAvance {
  id: number;
  campaignId: string;
  nombre: string;
  enAvance: boolean;
  modo: ModoAvance;
}

export interface ConfigAvance {
  automatico: boolean;
  cadaMinutos: number;
  horaInicio: string;
  horaFin: string;
  enlacePropio: boolean;
  hayEnlaceAlertas: boolean;
  ultimoEnvio: string | null;
  ultimoResultado: string | null;
  proximoEnvio: string | null;
  campanas: CampanaAvance[];
}

export interface EnvioAvance {
  mensajes: number;
  campanas: number;
  agentes: number;
  avisos: string[];
}

/** Plantilla del mensaje del avance en Teams. */
export type TipoBloqueAvance = 'CAMPANAS' | 'ASESORES' | 'FREE' | 'COORDINADORES';
export type OrdenAvance = 'COORDINADOR' | 'MENOR_PORCENTAJE' | 'MAYOR_PORCENTAJE' | 'MAS_GESTIONADOS' | 'NOMBRE';
export type ColoresAvance = 'RELATIVO' | 'FIJO' | 'NINGUNO';

export interface ColumnaAvance {
  campo: string;
  titulo: string;
  visible: boolean;
}

export interface BloqueAvance {
  tipo: TipoBloqueAvance;
  titulo: string;
  visible: boolean;
  columnas: ColumnaAvance[];
}

export interface PlantillaAvance {
  modo: 'VISUAL' | 'AVANZADO';
  titulo: string;
  colorTitulo: ColorTexto;
  subtitulo: string;
  mensaje: string;
  envio: 'UNO' | 'POR_COORDINADOR';
  coordinadores: string[];
  lineaCoordinadores: string;
  encabezadoCoordinador: string;
  bloques: BloqueAvance[];
  orden: OrdenAvance;
  soloPorDebajoDe: number | null;
  colores: ColoresAvance;
  rojoHasta: number;
  amarilloHasta: number;
  piePagina: string;
  jsonAvanzado: string | null;
}

export interface AyudaAvance {
  porDefecto: PlantillaAvance;
  campos: Record<TipoBloqueAvance, { variable: string; tituloPorDefecto: string; ancho: number }[]>;
  variables: Record<string, string>;
  variablesFila: Record<string, string>;
}

export interface VistaPreviaAvance {
  tarjetas: unknown[];
  bytes: number[];
  advertencias: string[];
}

// ---- Cargue de listas y bitácora ----

export interface VistaBase {
  archivo: string;
  formato: 'PREDICTIVA' | 'PREVIEW' | '';
  registros: number;
  bloques: number;
  cargable: boolean;
  motivos: string[];
  troncal: string;
}

export type EstadoCargue = 'EN_COLA' | 'CARGANDO' | 'CARGADA' | 'REVISAR' | 'ERROR';

export interface FilaBitacora {
  id: number;
  operacionId: number;
  campanaId: number;
  campaignId: string;
  nombreCampana: string | null;
  nombreLista: string;
  horaInicio: string;
  horaFinal: string;
  registrosCargados: number;
  totalGestionado: number | null;
  estrategiaMarcacion: string | null;
  descargaInforme: string | null;
  troncal: string | null;
  remarcaciones: number;
  estadoCargue: EstadoCargue;
  bloquesConfirmados: number;
  bloquesTotal: number;
  mensaje: string | null;
  observacion: string;
}

export interface EstadoCargueOperacion {
  carpeta: string | null;
  bases: VistaBase[];
  aviso: string | null;
  filasHoy: FilaBitacora[];
  cargando: boolean;
}

export interface SolicitudCargue {
  archivo: string;
  campanaId: number;
  horaInicio: string;
  horaFinal: string;
}

export interface AjustesBitacora {
  rutaManual: string | null;
  carpetaSalida: string | null;
  carpetaExportes: string | null;
  pausaSegundos: number;
}

export interface CampanaActiva {
  campanaId: number;
  operacionId: number;
  operacion: string;
  campaignId: string;
  nombre: string;
  tipo: string;
  conBase: boolean;
}

export interface DiaBitacora {
  fecha: string;
  filas: FilaBitacora[];
  activas: CampanaActiva[];
  ajustes: AjustesBitacora;
  estado: { ultimoEmparejado: string | null; pendienteEscribir: boolean; ultimoError: string | null };
}

export interface ResultadoCierre {
  campanaId: number;
  campaignId: string;
  gestionados: number | null;
  archivo: string | null;
  error: string | null;
}

export interface ResultadoRemarcar {
  remarcados: number;
  fallidos: string[];
}

export interface ListadoCarpetas {
  ruta: string;
  padre: string | null;
  carpetas: { nombre: string; ruta: string }[];
  archivos: { nombre: string; ruta: string }[];
}
