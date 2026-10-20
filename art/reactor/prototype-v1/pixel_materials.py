"""Native Blender shaders: explicit texel patterns, no noise or image postprocess."""
import bpy


def pixel_material(name):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nodes, links = mat.node_tree.nodes, mat.node_tree.links
    nodes.clear()

    def math(op, a, b=0):
        n = nodes.new('ShaderNodeMath')
        n.operation = op
        for value, socket in zip((a, b), n.inputs):
            if isinstance(value, (float, int)):
                socket.default_value = value
            else:
                links.new(value, socket)
        return n.outputs[0]

    uv = nodes.new('ShaderNodeUVMap')
    uv.uv_map = 'BlockUnits'
    sep = nodes.new('ShaderNodeSeparateXYZ')
    links.new(uv.outputs[0], sep.inputs[0])
    u = math('FLOOR', math('MULTIPLY', sep.outputs[0], 16))
    v = math('FLOOR', math('MULTIPLY', sep.outputs[1], 16))
    # BlockUnits follows the long grain axis; positions stay in block units.
    if 'wood' in name:
        lane = math('FLOORED_MODULO', v, 4)
        run = math('FLOORED_MODULO', math('ADD', u, math('MULTIPLY', v, 3)), 16)
        # Four longitudinal lanes; sparse short notches instead of noise.
        value = math('MULTIPLY', lane, .17)
        value = math('ADD', value, math('MULTIPLY', math('LESS_THAN', run, 4), .20))
        palette = ['39291d', '503922', '64472a', '795632', '896339']
    elif name.startswith('Masonry'):
        row = math('FLOOR', math('DIVIDE', v, 8))
        x = math('FLOORED_MODULO', math('ADD', u, math('MULTIPLY', row, 8)), 16)
        y = math('FLOORED_MODULO', v, 8)
        mortar = math('MAXIMUM', math('LESS_THAN', x, 1), math('LESS_THAN', y, 1))
        edge = math('MAXIMUM', math('COMPARE', x, 1), math('COMPARE', y, 1))
        patch = math('FLOORED_MODULO', math('ADD', math('FLOOR', math('DIVIDE', x, 4)),
                                         math('FLOOR', math('DIVIDE', y, 3))), 3)
        value = math('ADD', .43, math('MULTIPLY', patch, .09))
        value = math('ADD', value, math('MULTIPLY', edge, .35))
        value = math('MULTIPLY', value, math('SUBTRACT', 1, mortar))
        palette = ['3c4141', '535a58', '686e69', '717770', '8b9187']
    else:
        # Keep metal broad faces quiet. One-pixel face rims express construction.
        local = nodes.new('ShaderNodeUVMap'); local.uv_map = 'Face01'
        size = nodes.new('ShaderNodeUVMap'); size.uv_map = 'FaceSize'
        xy = nodes.new('ShaderNodeSeparateXYZ'); wh = nodes.new('ShaderNodeSeparateXYZ')
        links.new(local.outputs[0], xy.inputs[0]); links.new(size.outputs[0], wh.inputs[0])
        dx = math('MULTIPLY', math('MINIMUM', xy.outputs[0], math('SUBTRACT', 1, xy.outputs[0])), wh.outputs[0])
        dy = math('MULTIPLY', math('MINIMUM', xy.outputs[1], math('SUBTRACT', 1, xy.outputs[1])), wh.outputs[1])
        boundary = math('LESS_THAN', math('MINIMUM', dx, dy), 1/16)
        # Thin lips themselves are a single texel; no artificial subtexel outline.
        enough = math('GREATER_THAN', math('MINIMUM', wh.outputs[0], wh.outputs[1]), .13)
        rim = math('MULTIPLY', boundary, enough)
        value = math('SUBTRACT', .55, math('MULTIPLY', rim, .40))
        if 'highlight' in name:
            value = math('ADD', value, .22)
        palette = (['4b3823', '70502b', '9e753b', 'bd944c', 'dfbd71'] if 'brass' in name
                   else ['252d2e', '364142', '4b5758', '637071', '87918c'])

    ramp = nodes.new('ShaderNodeValToRGB')
    ramp.label = 'Authored five-color texel palette; constant steps'
    ramp.color_ramp.interpolation = 'CONSTANT'
    for i, code in enumerate(palette):
        el = ramp.color_ramp.elements[i] if i < 2 else ramp.color_ramp.elements.new(i/5)
        el.position = i/5
        srgb = [int(code[j:j+2],16)/255 for j in (0,2,4)]
        el.color = (*[c/12.92 if c <= .04045 else ((c+.055)/1.055)**2.4 for c in srgb], 1)
    links.new(value, ramp.inputs[0])
    # Flat game-like per-face lighting. No metallic reflections or continuous AO.
    geo = nodes.new('ShaderNodeNewGeometry')
    dot = nodes.new('ShaderNodeVectorMath'); dot.operation = 'DOT_PRODUCT'
    dot.inputs[1].default_value = (-.35,-.55,.75)
    links.new(geo.outputs['Normal'], dot.inputs[0])
    shade = math('ADD', .70, math('MULTIPLY', math('MAXIMUM', dot.outputs['Value'], 0), .30))
    multiply = nodes.new('ShaderNodeMixRGB'); multiply.blend_type = 'MULTIPLY'
    multiply.inputs[0].default_value = 1
    links.new(ramp.outputs[0], multiply.inputs[1]); links.new(shade, multiply.inputs[2])
    emission = nodes.new('ShaderNodeEmission')
    links.new(multiply.outputs[0], emission.inputs['Color'])
    out = nodes.new('ShaderNodeOutputMaterial'); links.new(emission.outputs[0], out.inputs[0])
    mat['texels_per_block'] = 16
    mat['pattern'] = 'Explicit UV pixel pattern; no Noise, PBR reflection or image postprocessing'
    return mat


def box_uv(mesh, center, size, name):
    """Face-aligned UVs in world block units, not normalized stretched textures."""
    layers = [mesh.uv_layers.new(name=n) for n in ('BlockUnits','Face01','FaceSize')]
    grain_axis = 2 if 'wood Z' in name else (1 if 'wood Y' in name else 0)
    for face in mesh.polygons:
        normal = max(range(3), key=lambda a: abs(face.normal[a]))
        axes = [a for a in range(3) if a != normal]
        if 'wood' in name and grain_axis in axes:
            axes = [grain_axis, next(a for a in axes if a != grain_axis)]
        for li in face.loop_indices:
            p = mesh.vertices[mesh.loops[li].vertex_index].co
            a,b = axes
            layers[0].data[li].uv = (p[a]+center[a]+.5, p[b]+center[b]+.5)
            layers[1].data[li].uv = (p[a]/size[a]+.5, p[b]/size[b]+.5)
            layers[2].data[li].uv = (size[a],size[b])
