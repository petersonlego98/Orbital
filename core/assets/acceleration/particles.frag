#version 300 es
precision mediump float;
uniform sampler2D atlas;
in vec2 uv;
in vec4 color;
out vec4 fragColor;
void main(){
    fragColor = texture(atlas, uv) * color;
}
