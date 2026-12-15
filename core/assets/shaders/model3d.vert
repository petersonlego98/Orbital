attribute vec4 a_position;
attribute vec3 a_normal;
attribute vec2 a_texCoord0;
attribute float a_ao;

uniform mat4 u_proj;
uniform mat4 u_trans;
uniform mat4 u_shadowproj;

varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_world;
varying vec3 v_shadow;
varying vec2 v_texCoords;
varying float v_ao;

void main(){
    vec4 world = u_trans * a_position;
    v_world = world.xyz;
    v_local = a_position.xyz;
    v_normal = a_normal;
    v_texCoords = a_texCoord0;
    v_ao = a_ao;
    v_shadow = (u_shadowproj * world).xyz * 0.5 + 0.5;
    gl_Position = u_proj * world;
}
