// World-space cloud density and front-to-back light integration.
float abyss_hash(vec2 p) {
    vec3 n = fract(vec3(p.xyx) * vec3(0.1031, 0.11369, 0.13787));
    n += dot(n, n.yzx + 19.19);
    return fract((n.x + n.y) * n.z);
}

float abyss_noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(abyss_hash(i), abyss_hash(i + vec2(1, 0)), f.x),
               mix(abyss_hash(i + vec2(0, 1)), abyss_hash(i + vec2(1, 1)), f.x), f.y);
}

vec4 abyss_cloud(vec3 eye, vec3 ray, float reach, vec3 sky, vec3 weather, vec3 sun, vec2 band) {
    const float horizon = 15000.0;
    float enter = 0.0, leave = min(reach, horizon);
    float centerY = band.x + 113.0;
    float edgeY = eye.y + ray.y * leave;
    float closestY = clamp(centerY, min(eye.y, edgeY), max(eye.y, edgeY));
    float fringe = 1.0 - smoothstep(65.0, 330.0, abs(closestY - centerY));
    float flatRay = 1.0 - smoothstep(0.11, 0.42, abs(ray.y));
    float haze = mix(0.60, 0.77, weather.y) * fringe * flatRay * smoothstep(440.0, 4500.0, leave);
    vec3 hazeColor = mix(sky, vec3(0.49, 0.57, 0.69) * weather.x, 0.62);
    vec4 background = vec4(hazeColor, haze);
    if (abs(ray.y) > 0.00005) {
        vec2 cross = (band - eye.y) / ray.y;
        enter = max(0.0, min(cross.x, cross.y));
        leave = min(leave, max(cross.x, cross.y));
    } else if (eye.y < band.x || eye.y > band.y) {
        return background;
    }

    float path = min(leave - enter, 340.0 + enter * 0.63);
    if (path <= 0.0) return background;

    // At long range the small octaves fade before they can alias the edge of a bank.
    int steps = int(clamp(ceil(path / 13.0), 4.0, 16.0));
    float stride = path / float(steps);
    float filtering = max(smoothstep(26.0, 130.0, stride), smoothstep(1800.0, 4800.0, enter));
    float detail = 1.0 - filtering;
    vec2 wind = weather.z * vec2(1.48, -0.62);
    vec2 lightShift = (sun.xz + vec2(-0.43, 0.28)) * 0.38;
    float dusk = (1.0 - smoothstep(0.03, 0.56, abs(sun.y))) * (1.0 - weather.y);
    float glow = pow(max(dot(ray, sun), 0.0), 11.0) * dusk;
    vec3 shadow = mix(vec3(0.36, 0.45, 0.57), vec3(0.34, 0.40, 0.51), weather.y);
    vec3 lit = mix(vec3(0.94, 0.96, 0.99), vec3(1.00, 0.76, 0.63), dusk * 0.56 + glow * 0.32);
    lit = mix(lit, vec3(0.68, 0.72, 0.79), weather.y);
    vec3 accumulated = vec3(0.0);
    float transmission = 1.0;
    for (int i = 0; i < 16; ++i) {
        if (i >= steps || transmission < 0.007) break;
        float distanceAlongRay = enter + (float(i) + 0.5) * stride;
        vec3 p = eye + ray * distanceAlongRay;
        vec2 site = p.xz - wind;
        vec2 warp = vec2(0.71, -0.54) * (abyss_noise(site / 910.0) - 0.5);
        float sheet = abyss_noise(site / 455.0 + warp);
        vec2 folds = site / 163.0 + warp + vec2(0.0039, -0.0026) * (p.y - band.x);
        float coarseBillow = abyss_noise(folds);
        float billow = mix(coarseBillow, sheet, .81 * filtering);
        float grain = mix(0.5, abyss_noise(site / 57.0 - warp + vec2(0.0105, 0.0077) * p.y), detail);
        float uplift = smoothstep(0.19, 0.87, 0.55 * sheet + 0.45 * billow);
        float crest = smoothstep(0.18, 0.85, 0.59 * billow + 0.41 * grain);
        float floorY = band.x + 19.0 + 34.0 * billow;
        float roofY = min(band.y - 17.0, band.x + 71.0 + 106.0 * uplift + 42.0 * crest + 16.0 * weather.y);
        float lower = smoothstep(floorY - 16.0, floorY + 36.0, p.y);
        float upper = 1.0 - smoothstep(roofY - 34.0, roofY + 17.0, p.y);
        float opacity = lower * upper * mix(0.032, 0.086, 0.46 * billow + 0.38 * sheet + 0.16 * grain);
        opacity *= (1.0 + 0.52 * weather.y) * (1.0 - smoothstep(horizon * 0.69, horizon, distanceAlongRay));
        if (opacity < 0.0001) continue;

        float flank = abyss_noise(folds + lightShift);
        float side = (coarseBillow - flank) * (1.29 - 0.49 * weather.y) * detail;
        float height = clamp((p.y - floorY) / max(30.0, roofY - floorY), 0.0, 1.0);
        float light = 0.40 * height + 0.35 * crest + 0.17 * sheet + 0.08 * grain + side;
        float sunlit = smoothstep(0.15, 0.94, light);
        vec3 color = mix(shadow, lit, sunlit) * weather.x;
        vec3 nighttime = vec3(0.040, 0.057, 0.087);
        color = mix(nighttime, color, smoothstep(0.14, 0.46, weather.x));
        color = mix(color, sky, 0.75 * smoothstep(1800.0, 10300.0, distanceAlongRay));
        float segmentTransmission = exp(-opacity * stride);
        float alpha = 1.0 - segmentTransmission;
        accumulated += transmission * alpha * color;
        transmission *= segmentTransmission;
    }
    accumulated += transmission * haze * hazeColor;
    transmission *= 1.0 - haze;
    float alpha = 1.0 - transmission;
    return alpha < 0.002 ? vec4(0.0) : vec4(accumulated / alpha, alpha);
}
