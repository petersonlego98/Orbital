// Unlit: as unidades terrestres usam o sprite 2D como textura e nao podem ter as cores
// alteradas por sol, sombra ou brilho. A separacao entre partes vem da geometria, nao da luz.
uniform sampler2D u_texture;
uniform vec3 u_tint;
uniform float u_alpha;

varying vec2 v_texCoords;

void main(){
    vec4 texel = texture2D(u_texture, v_texCoords);
    gl_FragColor = vec4(texel.rgb * u_tint, u_alpha);
}
