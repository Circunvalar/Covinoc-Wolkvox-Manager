/** Clave temporal aleatoria de 12 caracteres con letras y números (sin caracteres confusos). */
export function generarClave(): string {
  const letras = 'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ';
  const numeros = '23456789';
  const todos = letras + numeros;
  const azar = new Uint32Array(12);
  crypto.getRandomValues(azar);
  let clave = letras[azar[0] % letras.length] + numeros[azar[1] % numeros.length];
  for (let i = 2; i < azar.length; i++) clave += todos[azar[i] % todos.length];
  return clave;
}
