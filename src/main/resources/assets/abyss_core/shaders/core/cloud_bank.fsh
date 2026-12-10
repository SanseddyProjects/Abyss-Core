#version 150
#moj_import <abyss_core:cloud_bank.glsl>
uniform mat4 AbyssInvViewProj;
uniform vec3 AbyssEye;
uniform vec3 AbyssSky;
uniform vec3 AbyssWeather;
uniform float AbyssRoof;
in vec2 vClip;
out vec4 fragColor;
void main() {
    if (AbyssRoof > 0.5) {
        fragColor = vec4(AbyssSky, 1.0);
        return;
    }
    vec4 farPos = AbyssInvViewProj * vec4(vClip, 1.0, 1.0);
    vec3 ray = normalize(farPos.xyz);
    fragColor = abyss_cloud(AbyssEye, ray * 58000.0, AbyssSky, AbyssWeather);
    // Upper and lower horizons merge into the sky instead of showing the
    // far end of the limited ray. Do not thin the bank from inside it.
    float eyeH = AbyssEye.y;
    float awayFromBank = max(smoothstep(ABYSS_CLOUD_TOP, ABYSS_CLOUD_TOP + 45.0, eyeH), 1.0 - smoothstep(ABYSS_CLOUD_BOTTOM - 45.0, ABYSS_CLOUD_BOTTOM, eyeH));
    fragColor.a *= mix(1.0, smoothstep(0.022, 0.080, abs(ray.y)), awayFromBank);
}
