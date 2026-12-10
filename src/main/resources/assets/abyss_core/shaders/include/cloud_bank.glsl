// Shared by the background and the native Chunks3 terrain color pass.
const float ABYSS_CLOUD_BOTTOM = 1120.0;
const float ABYSS_CLOUD_TOP = ABYSS_CLOUD_BOTTOM + 10.0;

float abyss_ramp(float a, float b, float h) {
    float t = clamp((h - a) / (b - a), 0.0, 1.0);
    return (b - a) * t*t*t * (1.0 - 0.5*t) + max(h - b, 0.0);
}

float abyss_column(float h) {
    return abyss_ramp(ABYSS_CLOUD_BOTTOM, ABYSS_CLOUD_BOTTOM + 1.7, h)
         - abyss_ramp(ABYSS_CLOUD_TOP - 1.7, ABYSS_CLOUD_TOP, h);
}

float abyss_hash(vec2 p) {
    vec3 n = fract(vec3(p.xyx) * vec3(0.1031, 0.11369, 0.13787));
    n += dot(n, n.yzx + 19.19);
    return fract((n.x + n.y) * n.z);
}

float abyss_noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(abyss_hash(i), abyss_hash(i + vec2(1,0)), f.x),
               mix(abyss_hash(i + vec2(0,1)), abyss_hash(i + vec2(1,1)), f.x), f.y);
}

float abyss_billows(vec2 xz, float distanceToCloud) {
    vec2 flow = xz + vec2(150.0,-220.0) * (abyss_noise(xz / 1650.0) - 0.5);
    float broad = abyss_noise(flow / 740.0) * 0.62;
    float gathers = abyss_noise(flow / 295.0 + vec2(21.3, 10.1)) * 0.27;
    float detail = mix(abyss_noise(flow / 122.0 + 41.7), 0.5, smoothstep(7300.0, 15000.0, distanceToCloud)) * 0.11;
    return broad + gathers + detail;
}

// Sample the face the eye is looking into. Two height estimates give the
// billows relief and parallax instead of drawing a screen-aligned texture.
vec3 abyss_cloudLight(vec3 eye, vec3 ray, float reach, vec3 sky, vec3 weather) {
    float h = eye.y;
    float down = smoothstep(ABYSS_CLOUD_BOTTOM, ABYSS_CLOUD_TOP, h);
    float face = mix(ABYSS_CLOUD_BOTTOM + 1.5, ABYSS_CLOUD_TOP - 1.5, down);
    vec2 wind = weather.z * vec2(3.2, -1.35);
    float dy = (ray.y < 0.0 ? -1.0 : 1.0) * max(abs(ray.y), 0.013);
    float range = min(reach, 30000.0);
    float advance = clamp((face - h) / dy, 0.0, range);
    vec2 p = eye.xz + ray.xz * advance - wind;
    float swell = abyss_billows(p, advance);
    float relief = mix(-1.0, 1.0, down) * (swell - 0.5) * 2.8;
    float corrected = clamp((face + relief - eye.y) / dy, 0.0, range);
    vec2 correctedSite = eye.xz + ray.xz * corrected - wind;
    p = mix(p, correctedSite, 0.67);
    float shape = abyss_billows(p, advance) * .85 + .15 * abyss_noise((p + wind * .27) / 140.0 + 51.3);
    float flank = abyss_billows(p + vec2(-115.0, 75.0), advance);
    float softLight = smoothstep(0.18, 0.79, shape + (shape - flank) * 0.62);
    float faceLight = mix(0.71, 1.0, down);
    vec3 shaded = vec3(0.57, 0.65, 0.77) * faceLight;
    vec3 bright = vec3(0.995, 0.985, 0.98) * mix(0.83, 1.0, down);
    vec3 cloud = mix(shaded, bright, softLight) * weather.x * mix(1.0, 0.75, weather.y);
    float core = smoothstep(ABYSS_CLOUD_BOTTOM, ABYSS_CLOUD_BOTTOM + 3.0, h) * (1.0 - smoothstep(ABYSS_CLOUD_TOP - 3.0, ABYSS_CLOUD_TOP, h));
    float haze = max(smoothstep(9300.0, 24500.0, advance), 0.94 * core);
    return mix(cloud, sky, haze);
}

vec4 abyss_cloud(vec3 eye, vec3 delta, vec3 sky, vec3 weather) {
    float reach = length(delta);
    if (reach < 1.0) return vec4(0.0);
    float from = eye.y;
    float to = from + delta.y;
    if (min(from, to) >= ABYSS_CLOUD_TOP || max(from, to) <= ABYSS_CLOUD_BOTTOM) return vec4(0.0);
    float mid = (from + to) * 0.5;
    float share = abs(delta.y) > 0.5
        ? clamp((abyss_column(to) - abyss_column(from)) / delta.y, 0.0, 1.0)
        : smoothstep(ABYSS_CLOUD_BOTTOM, ABYSS_CLOUD_BOTTOM + 1.7, mid) * (1.0 - smoothstep(ABYSS_CLOUD_TOP - 1.7, ABYSS_CLOUD_TOP, mid));
    float optical = share * reach;
    float coverage = mix(1.0 - exp(-0.40 * optical), 1.0, smoothstep(2.7, 7.6, optical));
    if (coverage < 0.003) return vec4(0.0);
    return vec4(abyss_cloudLight(eye, delta / reach, reach, sky, weather), coverage);
}
