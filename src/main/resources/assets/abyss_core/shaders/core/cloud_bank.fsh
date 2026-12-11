#version 150
#moj_import <abyss_core:cloud_bank.glsl>
uniform mat4 AbyssInvViewProj;
uniform vec3 AbyssEye;
uniform vec3 AbyssSky;
uniform vec3 AbyssWeather;
uniform vec3 AbyssSun;
uniform vec2 AbyssBand;
uniform vec2 AbyssDepthScale;
uniform sampler2D AbyssDepth;
uniform float AbyssRoof;
in vec2 vClip;
out vec4 fragColor;
void main() {
    vec2 uv = (vClip * 0.5 + 0.5) * AbyssDepthScale;
    float depth = texture(AbyssDepth, uv).r;
    bool sky = depth >= 1.0;
    if (sky && AbyssRoof > 0.5) {
        fragColor = vec4(AbyssSky, 1.0);
        return;
    }
    vec4 pos = AbyssInvViewProj * vec4(vClip, sky ? 0.99999 : depth * 2.0 - 1.0, 1.0);
    // LevelRenderer's model-view matrix is rotation-only, so this is a camera-relative world offset.
    vec3 cameraRelativeEnd = pos.xyz / pos.w;
    vec3 ray = normalize(cameraRelativeEnd);
    float reach = sky ? 15000.0 : length(cameraRelativeEnd);
    fragColor = abyss_cloud(AbyssEye, ray, reach, AbyssSky, AbyssWeather, AbyssSun, AbyssBand);
    if (fragColor.a <= 0.0) discard;
}
