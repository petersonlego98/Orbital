attribute vec4 a_position;
attribute vec3 a_normal;
attribute vec4 a_color;

uniform mat4 u_proj;
uniform mat4 u_trans;
varying vec3 v_local;
varying vec3 v_normal;
varying vec3 v_color;
varying vec3 v_radial;

void main(){
    v_local = normalize(a_position.xyz);
    v_normal = (u_trans * vec4(a_normal, 0.0)).xyz;
    v_radial = (u_trans * vec4(v_local, 0.0)).xyz;
    v_color = a_color.rgb;
    gl_Position = u_proj * u_trans * a_position;
}
