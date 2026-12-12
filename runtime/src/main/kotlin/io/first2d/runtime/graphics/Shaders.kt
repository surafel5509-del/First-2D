package io.first2d.runtime.graphics

internal object Shaders {
    const val vertex = """
        attribute vec4 a_position;
        attribute vec4 a_color;
        attribute vec2 a_texCoord0;
        uniform mat4 u_projTrans;
        varying vec4 v_color;
        varying vec2 v_texCoords;
        void main() {
            v_color = a_color;
            v_color.a *= 255.0/254.0;
            v_texCoords = a_texCoord0;
            gl_Position = u_projTrans * a_position;
        }
    """
    const val normal = """
        #ifdef GL_ES
        precision mediump float;
        #endif
        varying vec4 v_color;
        varying vec2 v_texCoords;
        uniform sampler2D u_texture;
        uniform sampler2D u_normal;
        void main() {
            vec3 n = normalize(texture2D(u_normal, v_texCoords).rgb * 2.0 - 1.0);
            float lambert = max(0.0, dot(n, normalize(vec3(-0.5,0.7,0.6))));
            vec4 albedo = texture2D(u_texture, v_texCoords) * v_color;
            gl_FragColor = vec4(albedo.rgb * (0.25 + 0.95 * lambert), albedo.a);
        }
    """
}
