"""Blender-only, non-runtime reactor appearance prototype.

Run: blender --background --python build_scene.py -- --out output
Edit config.json and rerun to change dimensions; 1 Blender unit = 1 MC block.
No source textures, species generator, or Java files are read or rewritten.
"""
import argparse
import json
import math
import random
import sys
from pathlib import Path

import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from pixel_materials import pixel_material, box_uv
parser = argparse.ArgumentParser()
parser.add_argument('--config', type=Path, default=HERE / 'config.json')
parser.add_argument('--out', type=Path, default=HERE / 'output')
parser.add_argument('--only', default='', help='Comma-separated scene names to render')
parser.add_argument('--no-render', action='store_true')
args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else [])
CFG = json.loads(args.config.read_text(encoding='utf-8'))
OUT = args.out.resolve()
OUT.mkdir(parents=True, exist_ok=True)
random.seed(17)
bpy.ops.wm.read_factory_settings(use_empty=True)
REPORT = {'units': '1 Blender unit = 1 Minecraft block', 'variants': [],
          'scope': 'Offline prototype AABB checks, NOT Minecraft capability or raycast tests'}
ACTIVE = None
MODEL = None


def material(name, color, metal=0, rough=.5, grain=None):
    if grain:
        return pixel_material(name)
    m = bpy.data.materials.new(name)
    m.diffuse_color = (*color, 1)
    m.use_nodes = True
    n = m.node_tree.nodes
    p = n.get('Principled BSDF')
    p.inputs['Base Color'].default_value = (*color, 1)
    p.inputs['Metallic'].default_value = metal
    p.inputs['Roughness'].default_value = rough
    return m


BRASS = material('Frame | pixel brass', (.42, .22, .046), .22, .72, grain=(1.6,1.6,1.6))
BRASS_LIGHT = material('Rivets | pixel brass highlight', (.59, .35, .082), .20, .63, grain=(1,1,1))
IRON = material('Mechanism | pixel graphite iron', (.075, .085, .087), .18, .74, grain=(2,2,2))
WOOD_V = material('Frame | pixel wood Z grain', (.23, .09, .027), rough=.86, grain=(4,4,.45))
WOOD_H = material('Frame | pixel wood X grain', (.23, .09, .027), rough=.86, grain=(.45,4,4))
WOOD_Y = material('Frame | pixel wood Y grain', (.23, .09, .027), rough=.86, grain=(4,.45,4))
STONE = [material('Masonry | pixel gray %02d' % i, (.19+i*.009, .205+i*.009, .21+i*.009), rough=.94,
                  grain=(1.7,1.7,1.7)) for i in range(5)]
CREAM = material('Gauge | ivory face', (.83, .76, .57), rough=.6)
RED = material('Gauge | red pointer', (.5, .025, .015), rough=.5)
GLASS_EDGE = material('Glass | pale edge', (.38, .62, .63), .25, .3)
FLOOR = material('Studio | neutral sand', (.18, .175, .16), rough=.9)
TEXT = material('Presentation | ivory', (.85, .81, .7), rough=1)
text_nodes = TEXT.node_tree.nodes
text_emission = text_nodes.new('ShaderNodeEmission')
text_emission.inputs['Color'].default_value = (.025,.022,.018,1)
TEXT.node_tree.links.new(text_emission.outputs[0], text_nodes.get('Material Output').inputs['Surface'])


def transparent_material(name, color, amount):
    m = material(name, color, rough=.23)
    n = m.node_tree.nodes
    p = n.get('Principled BSDF')
    tr = n.new('ShaderNodeBsdfTransparent')
    mix = n.new('ShaderNodeMixShader')
    mix.inputs[0].default_value = amount
    m.node_tree.links.new(tr.outputs[0], mix.inputs[1])
    m.node_tree.links.new(p.outputs[0], mix.inputs[2])
    m.node_tree.links.new(mix.outputs[0], n.get('Material Output').inputs['Surface'])
    m.surface_render_method = 'DITHERED'
    return m


GLASS = transparent_material('Preview | clear glass surface, not game shader', (.35, .65, .67), .09)
WATER = transparent_material('Preview | water tint, not chemical state', (.025, .30, .28), .42)


def adopt(obj, name, mat):
    obj.name = name
    for c in list(obj.users_collection):
        c.objects.unlink(obj)
    ACTIVE.objects.link(obj)
    if mat:
        obj.data.materials.append(mat)
    return obj


def box(name, center, size, mat, bevel=0):
    # Direct mesh creation avoids context-sensitive transform operators.
    x, y, z = (d / 2 for d in size)
    verts = [(-x,-y,-z),(-x,-y,z),(-x,y,-z),(-x,y,z),
             (x,-y,-z),(x,-y,z),(x,y,-z),(x,y,z)]
    faces = [(0,4,6,2),(1,3,7,5),(0,1,5,4),(2,6,7,3),(0,2,3,1),(4,5,7,6)]
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], [tuple(reversed(face)) for face in faces])
    mesh.update()
    box_uv(mesh, center, size, mat.name)
    assert all(p.normal.dot(p.center)>0 for p in mesh.polygons), name+' has inward normals'
    obj = bpy.data.objects.new(name, mesh)
    ACTIVE.objects.link(obj)
    obj.location = center
    obj.data.materials.append(mat)
    if bevel and not mat.get('texels_per_block'):
        mod = obj.modifiers.new('Preview micro edge', 'BEVEL')
        mod.width = bevel
        mod.segments = 1
    return obj


def cylinder(name, center, radius, depth, mat, axis='Z', vertices=12):
    bpy.ops.mesh.primitive_cylinder_add(vertices=vertices, radius=radius, depth=depth, location=center)
    obj = adopt(bpy.context.object, name, mat)
    if axis == 'Y': obj.rotation_euler.x = math.pi/2
    if axis == 'X': obj.rotation_euler.y = math.pi/2
    return obj


def surface(face, u, z, outward=0):
    n = MODEL['width']
    if face == 'front': return (u-n/2, -n/2-outward, z)
    if face == 'right': return (n/2+outward, u-n/2, z)
    if face == 'back': return (n/2-u, n/2+outward, z)
    return (-n/2-outward, n/2-u, z)


def facebox(name, face, u, z, width, height, depth, mat, outward=0, bevel=0):
    size = (width, depth, height) if face in ('front','back') else (depth,width,height)
    if mat==WOOD_H and face in ('right','left'): mat=WOOD_Y
    obj = box(name, surface(face,u,z,outward), size, mat, bevel)
    obj['face'] = face
    return obj


def facecyl(name, face, u, z, radius, depth, mat, outward):
    return cylinder(name, surface(face,u,z,outward), radius, depth, mat,
                    'Y' if face in ('front','back') else 'X')


def intersect(a, b):
    return min(a[1],b[1])-max(a[0],b[0]) > 1e-7 and min(a[3],b[3])-max(a[2],b[2]) > 1e-7


def subtract_rect(rect, cut):
    if not intersect(rect, cut): return [rect]
    x0,x1,y0,y1 = rect
    a,b = max(x0,cut[0]), min(x1,cut[1])
    c,d = max(y0,cut[2]), min(y1,cut[3])
    pieces = [(x0,a,y0,y1),(b,x1,y0,y1),(a,b,y0,c),(a,b,d,y1)]
    return [r for r in pieces if r[1]-r[0]>1e-6 and r[3]-r[2]>1e-6]


def trim_rect(face, rect, mat, name, depth=None, outward=None):
    pieces = [rect]
    for cut in MODEL['keepouts'][face]:
        pieces = [p for r in pieces for p in subtract_rect(r,cut)]
    for i, r in enumerate(pieces):
        for cut in MODEL['keepouts'][face]:
            assert not intersect(r,cut), (name,face,r,cut)
        depth = CFG['frame_depth'] if depth is None else depth
        outward = depth/2+.012 if outward is None else outward
        obj = facebox(name+'_%02d'%i,face,(r[0]+r[1])/2,(r[2]+r[3])/2,
                      r[1]-r[0],r[3]-r[2],depth,mat,outward)
        obj['layer'] = 'AutoFrame'
        MODEL['frame_rects'].append((face,r))


def frame():
    n,h=MODEL['width'],MODEL['height']
    w,e=CFG['frame_width'],CFG['brass_edge']
    for face in MODEL['keepouts']:
        # One global border, never repeated within wall tiles.
        for z0,z1 in [(0,w),(h-w,h)]:
            trim_rect(face,(0,n,z0,z1),BRASS,'Rim_bed')
            trim_rect(face,(w,n-w,z0+e,z1-e),WOOD_H,'Rim_wood',.025,.084)
            for z in (z0,z1-e):
                trim_rect(face,(0,n,z,z+e),BRASS_LIGHT,'Rim_brass_edge',.04,.096)
        for u0,u1 in [(0,w),(n-w,n)]:
            trim_rect(face,(u0,u1,w,h-w),BRASS,'Corner_wrap')
            trim_rect(face,(u0+e,u1-e,w,h-w),WOOD_V,'Corner_wood',.025,.084)
            for u in (u0,u1-e):
                trim_rect(face,(u,u+e,w,h-w),BRASS_LIGHT,'Corner_brass_edge',.04,.096)
        for u in (w/2,n-w/2):
            for z in (w/2,h-w/2):
                trim_rect(face,(u-w/2,u+w/2,z-w/2,z+w/2),BRASS,'Corner_joint',.045,.117)
                trim_rect(face,(u-.035,u+.035,z-.035,z+.035),BRASS_LIGHT,'Joint_rivet',.04,.16)
        # Regularly spaced tiny rim rivets, fixed pitch instead of scaled texture.
        for i in range(1,n):
            for z in (e/2,h-e/2):
                trim_rect(face,(i-.025,i+.025,z-.025,z+.025),BRASS_LIGHT,'Rim_rivet',.025,.126)
    # Close the external seam where the two perpendicular face wraps meet.
    for x in (-n/2,n/2):
        for y in (-n/2,n/2):
            obj=box('Corner_miter_spine',(x+math.copysign(.055,x),y+math.copysign(.055,y),h/2),
                    (.125,.125,h),BRASS_LIGHT)
            obj['layer']='AutoFrame'
            cap=box('Corner_top_cap',(x,y,h+.045),(.25,.25,.09),BRASS_LIGHT)
            cap['layer']='AutoFrame'
    for p in (-n/2+.0625,n/2-.0625):
        for center,size in [((0,p,h+.025),(n,.125,.05)),((p,0,h+.025),(.125,n,.05))]:
            obj=box('Top_rim_return',center,size,BRASS_LIGHT)
            obj['layer']='AutoFrame'


def glass_cell(face, u, z):
    # Transparent faces represent one glass wall cell, not a new thin-wall topology.
    facebox('Glass_surface',face,u,z,.974,.974,.02,GLASS,.012)
    for du in (-.48,.48): facebox('Glass_vertical_seam',face,u+du,z,.025,.98,.035,GLASS_EDGE,.025)
    for dz in (-.48,.48): facebox('Glass_horizontal_seam',face,u,z+dz,.98,.025,.035,GLASS_EDGE,.025)
    for du,dz in [(-.32,.28),(-.26,.34)]:
        facebox('Glass_pixel_glint',face,u+du,z+dz,.045,.065,.01,CREAM,.045)


def fittings(face,u,z,kind):
    name = kind+'_'+face
    facebox(name+'_plate',face,u,z,.64,.64,.10,IRON,.06,.014)
    facebox(name+'_brass',face,u,z,.57,.57,.045,BRASS,.12,.009)
    if kind in ('port','controller'):
        facecyl(name+'_flange',face,u,z,.245,.095,BRASS_LIGHT,.175)
        facecyl(name+'_neck',face,u,z,.165,.29,BRASS,.34)
        facecyl(name+'_dark_opening',face,u,z,.115,.012,IRON,.492)
        if kind=='controller':
            facebox(name+'_status',face,u+.23,z+.24,.06,.06,.025,RED,.157)
    elif kind=='gauge':
        facecyl(name+'_rim',face,u,z,.255,.085,BRASS_LIGHT,.177)
        facecyl(name+'_dial',face,u,z,.211,.012,CREAM,.225)
        for k in range(12):
            a=k*math.tau/12
            facebox(name+'_tick',face,u+.178*math.sin(a),z+.178*math.cos(a),.022,.033,.01,IRON,.235)
        pointer=facebox(name+'_needle',face,u+.046,z+.04,.022,.20,.014,RED,.25)
        if face in ('front','back'): pointer.rotation_euler.y=-.7
        else: pointer.rotation_euler.x=.7
        facecyl(name+'_pin',face,u,z,.031,.015,IRON,.265)
    elif kind=='thermometer':
        facebox(name+'_face',face,u,z,.18,.48,.025,CREAM,.16)
        facebox(name+'_column',face,u,z-.07,.035,.25,.017,RED,.183)
        for k in range(6): facebox(name+'_tick',face,u+.06,z-.18+k*.065,.034,.012,.012,IRON,.18)
    for du in (-.265,.265):
        for dz in (-.265,.265): facebox(name+'_bolt',face,u+du,z+dz,.038,.038,.03,BRASS_LIGHT,.16)


def glass_positions(n,h,mode):
    cells=set()
    if mode=='small': cells.add(('right',1,1))
    elif mode=='patch':
        for i in (1,2,3):
            for z in (2,3): cells.add(('front',i,z))
        for z in (1,2,3): cells.add(('right',2,z))
    else:
        for face in ('front','right'):
            for i in range(1,n-1):
                for z in range(1,h-1): cells.add((face,i,z))
    return cells


def build_model(name,n,h,mode,assembled=True,stress=False):
    global ACTIVE, MODEL
    assert 3<=n<=7 and 3<=h<=7
    random.seed(n*100+h)  # The before/after views use identical material assignments.
    col=bpy.data.collections.new(name+' | Reactor')
    ACTIVE=col
    MODEL={'width':n,'height':h,'keepouts':{f:[] for f in ('front','right','back','left')},'frame_rects':[]}
    if n==3:
        ports=[('front',1,1,'controller'),('front',2,1,'gauge'),('left',1,1,'port')]
    else:
        ports=[('front',n//2,1,'controller'),('front',1,h-2,'gauge'),
               ('front',n-2,1,'thermometer'),('right',1,1,'port')]
    if stress:
        ports=[('front',0,1,'port'),('front',1,h-1,'gauge'),
               ('front',2,0,'port'),('right',1,1,'thermometer')]
    # Keep-outs reserve 13/16-block square around a 0.64-block fitting plate.
    reserve=CFG['keepout_half_width']
    for face,i,z,kind in ports:
        MODEL['keepouts'][face].append((i+.5-reserve,i+.5+reserve,z+.5-reserve,z+.5+reserve))
    windows=glass_positions(n,h,mode)
    windows-=set((face,i,z) for face,i,z,_ in ports)
    # Unique physical masonry cells, including full floor and sealed roof.
    for x in range(n):
        for y in range(n):
            for z in range(h):
                if x not in (0,n-1) and y not in (0,n-1) and z not in (0,h-1): continue
                exposed=[]
                if y==0: exposed.append(('front',x,z))
                if x==n-1: exposed.append(('right',y,z))
                if y==n-1: exposed.append(('back',n-1-x,z))
                if x==0: exposed.append(('left',n-1-y,z))
                if any(cell in windows for cell in exposed):
                    for face,i,j in exposed: glass_cell(face,i+.5,j+.5)
                elif x==n//2 and y==n//2 and z==h-1:
                    box('Roof_stirrer_cell',(x+.5-n/2,y+.5-n/2,z+.5),(.98,.98,.98),IRON,.015)
                else:
                    box('Brick_%d_%d_%d'%(x,y,z),(x+.5-n/2,y+.5-n/2,z+.5),(.985,.985,.985),random.choice(STONE),.007)
    for face,i,z,kind in ports: fittings(face,i+.5,z+.5,kind)
    c=(n//2+.5-n/2)
    # Roof-mounted one-cell head; no decorative crossbeam implying unsupported mechanics.
    box('Stirrer_base',(c,c,h+.04),(.88,.88,.10),BRASS,.012)
    box('Stirrer_casing',(c,c,h+.35),(.62,.62,.52),WOOD_V,.012)
    for x in (-.30,.30):
        for y in (-.30,.30): box('Head_brass_corner',(c+x,c+y,h+.35),(.075,.075,.56),BRASS_LIGHT)
    for z in (h+.1,h+.60): box('Head_brass_rim',(c,c,z),(.70,.70,.07),BRASS)
    cylinder('Upward_kinetic_input',(c,c,h+.83),.125,.40,IRON,vertices=8)
    shaft_bottom=1+(h-2)*.22
    cylinder('Internal_shaft',(c,c,(shaft_bottom+h-1)/2),.09,h-1-shaft_bottom,IRON,vertices=8)
    radius=(n-2)*.70
    for a in (0,math.pi/2):
        blade=box('Impeller',(c,c,shaft_bottom), (radius,.12,.19),IRON,.007)
        blade.rotation_euler.z=a
    cylinder('Impeller_hub',(c,c,shaft_bottom),.17,.25,BRASS)
    liquid_z=1+(h-2)*.47
    box('Liquid_surface',(0,0,liquid_z),(n-2.04,n-2.04,.035),WATER)
    box('Liquid_volume',(0,0,(1+liquid_z)/2),(n-2.06,n-2.06,liquid_z-1),WATER)
    if assembled: frame()
    frame_objects=[o for o in col.objects if o.get('layer')=='AutoFrame']
    # Check actual generated 3D boxes, including corner spines and top returns.
    for obj in frame_objects:
        points=[v.co+obj.location for v in obj.data.vertices]
        lo=[min(p[k] for p in points) for k in range(3)]
        hi=[max(p[k] for p in points) for k in range(3)]
        for face,i,z,kind in ports:
            center=surface(face,i+.5,z+.5,.32)
            size=(2*reserve,.66,2*reserve) if face in ('front','back') else (.66,2*reserve,2*reserve)
            overlap=all(min(hi[k],center[k]+size[k]/2)-max(lo[k],center[k]-size[k]/2)>1e-6 for k in range(3))
            assert not overlap, (name,obj.name,face,i,z,'3D fitting keepout overlap')
    col['width_blocks']=n
    col['height_blocks']=h
    col['interior_ring_layers']=h-2
    col['frame_width_blocks']=CFG['frame_width']
    col['appearance_only']=True
    col['assembled_frame']=assembled
    REPORT['variants'].append({'name':name,'width':n,'height':h,'rings':h-2,
        'fittings':ports,'glass_cells':sorted(windows),'frame_pieces':len(MODEL['frame_rects']),
        'frame_objects_checked_3d':len(frame_objects),'inward_box_faces':0,
        'fitting_keepout_intersections':0,'assembled':assembled,
        'note':'Stress placements are geometry probes, not promises of valid port semantics' if stress else ''})
    return col


def new_scene(name):
    global ACTIVE
    scene=bpy.data.scenes.new(name)
    bpy.context.window.scene=scene
    stage=bpy.data.collections.new(name+' | Studio')
    scene.collection.children.link(stage)
    ACTIVE=stage
    scene.render.engine='CYCLES'
    scene.cycles.samples=CFG['render_samples']
    scene.cycles.use_denoising=True
    scene.cycles.filter_width=.5
    scene.cycles.transparent_max_bounces=16
    scene.render.resolution_x=CFG['render_width']
    scene.render.resolution_y=CFG['render_height']
    scene.render.resolution_percentage=100
    scene.render.image_settings.file_format='PNG'
    scene.world=bpy.data.worlds.new(name+' world')
    scene.world.use_nodes=True
    scene.world.node_tree.nodes['Background'].inputs[0].default_value=(.38,.40,.43,1)
    scene.world.node_tree.nodes['Background'].inputs[1].default_value=.45
    scene.view_settings.view_transform='Standard'
    scene.view_settings.exposure=0
    box('Studio_floor',(0,0,-.18),(200,200,.25),FLOOR)
    return scene


def camera(scene, pos, target, scale):
    data=bpy.data.cameras.new(scene.name+' camera')
    obj=bpy.data.objects.new(scene.name+' camera',data)
    ACTIVE.objects.link(obj)
    obj.location=pos
    obj.rotation_euler=(Vector(target)-obj.location).to_track_quat('-Z','Y').to_euler()
    data.type='ORTHO'
    data.ortho_scale=scale
    scene.camera=obj
    return obj


def area(name, pos, power, size, target=(0,0,2)):
    data=bpy.data.lights.new(name,'AREA')
    data.energy=power
    data.shape='DISK'
    data.size=size
    obj=bpy.data.objects.new(name,data)
    ACTIVE.objects.link(obj)
    obj.location=pos
    obj.rotation_euler=(Vector(target)-obj.location).to_track_quat('-Z','Y').to_euler()


def caption(scene, title, sub):
    scale=scene.camera.data.ortho_scale
    aspect=scene.render.resolution_x/scene.render.resolution_y
    for text,frac,y in [(title,.025,.445),(sub,.0105,.393)]:
        data=bpy.data.curves.new('Caption','FONT')
        data.body=text
        data.size=scale*frac
        data.extrude=0
        obj=bpy.data.objects.new('Caption '+text,data)
        ACTIVE.objects.link(obj)
        obj.data.materials.append(TEXT)
        obj.parent=scene.camera
        obj.location=(-scale*.455,scale/aspect*y,-1)


models={}
scenes=[]
for spec in CFG['variants']:
    n,h=spec['width'],spec['height']
    scene=new_scene(spec['name'])
    stage=ACTIVE
    col=build_model(spec['name'],n,h,spec['glass'])
    scene.collection.children.link(col)
    models[spec['name']]=col
    ACTIVE=stage
    camera(scene,(n*1.25,-n*2.6,h*1.15+2),(0,0,h*.50),(n+h+2)*1.18)
    area('Key',(-5,-8,13),2100,8)
    area('Fill',(8,-2,10),1700,7)
    area('Rim',(2,8,14),2400,6)
    caption(scene,spec['name'].upper()+'  /  %d x %d x %d'%(n,n,h),
            'BLENDER GEOMETRY STUDY  |  brass-edged wood / independent wall cells  |  not in game')
    scenes.append(scene)

# Matching before view uses the identical masonry and fitting layout.
spec=CFG['variants'][1]
n,h=spec['width'],spec['height']
scene=new_scene('Before')
stage=ACTIVE
random.seed(17)
before=build_model('Before',n,h,spec['glass'],False)
scene.collection.children.link(before)
ACTIVE=stage
camera(scene,(n*1.25,-n*2.6,h*1.15+2),(0,0,h*.50),(n+h+2)*1.18)
area('Key',(-5,-8,13),2100,8)
area('Fill',(8,-2,10),1700,7)
area('Rim',(2,8,14),2400,6)
caption(scene,'BEFORE  /  5 x 5 x 5','SAME BLOCK LAYOUT  |  automatic perimeter frame hidden')
scenes.append(scene)

scene=new_scene('Clearance')
stage=ACTIVE
stress=build_model('Clearance',3,3,'small',True,True)
scene.collection.children.link(stress)
ACTIVE=stage
camera(scene,(5,-8,5),(0,-.1,1.6),8)
area('Key',(-4,-8,10),1600,6)
area('Fill',(7,-2,7),1000,5)
caption(scene,'EDGE CLEARANCE','CORNER / TOP / BOTTOM FITTINGS  |  frame locally cut back  |  geometry probes only')
scenes.append(scene)

scene=new_scene('Overview')
for name,x in [('Small',-7),('Medium',0),('Large',9)]:
    obj=bpy.data.objects.new(name+' collection instance',None)
    obj.instance_type='COLLECTION'
    obj.instance_collection=models[name]
    obj.location=(x,0,0)
    ACTIVE.objects.link(obj)
camera(scene,(16,-32,20),(1,0,3.1),31)
area('Key',(-8,-12,18),5000,12)
area('Fill',(15,-5,15),3800,10)
area('Rim',(3,10,20),5500,10)
caption(scene,'REACTOR  /  CASING FRAME STUDY','3 x 3 x 3     /     5 x 5 x 5     /     7 x 7 x 7   |   fixed section, variable span   |   prototype v1')
scenes.append(scene)

# Independent dimensional sweep for fitting holes in all supported closed-shell sizes.
scene=new_scene('PixelCloseup')
scene.collection.children.link(models['Medium'])
camera(scene,(-4,-9,6.2),(-1.55,-2.5,4.05),3.0)
caption(scene,'BLENDER / PIXEL SURFACE','16 TEXELS PER BLOCK  |  native material render')
scenes.append(scene)

sweep=0
for n in range(3,8):
    for h in range(3,8):
        w=CFG['frame_width']
        strips=[(0,n,0,w),(0,n,h-w,h),(0,w,w,h-w),(n-w,n,w,h-w)]
        for i,z in [(0,0),(0,h-1),(n-1,0),(n-1,h-1),(0,h//2),(n//2,h-1)]:
            k=CFG['keepout_half_width']
            cut=(i+.5-k,i+.5+k,z+.5-k,z+.5+k)
            for strip in strips:
                for piece in subtract_rect(strip,cut):
                    assert not intersect(piece,cut)
            sweep+=1
REPORT['dimensional_sweep_cases']=sweep
REPORT['blender_version']=bpy.app.version_string
REPORT['config']=CFG
REPORT['materials']='Face UV in block units, explicit 16 texels/block patterns, flat face lighting, five-color palettes; no noise or image postprocessing'
pixel_mats=[m for m in bpy.data.materials if m.get('texels_per_block')]
assert len(pixel_mats)==11
assert all(not any(n.type in ('TEX_NOISE','TEX_WHITE_NOISE') for n in m.node_tree.nodes) for m in pixel_mats)
pixel_boxes=[o for o in bpy.data.objects if o.type=='MESH' and o.data.materials and o.data.materials[0].get('texels_per_block') and o.data.uv_layers.get('BlockUnits')]
assert pixel_boxes and all(tuple(o.scale)==(1,1,1) for o in pixel_boxes)
REPORT['pixel_material_check']={'materials':len(pixel_mats),'boxes_with_block_unit_uv':len(pixel_boxes),'texels_per_block':16,'noise_nodes':0,'image_postprocessing':False}
(OUT/'geometry-check.json').write_text(json.dumps(REPORT,indent=2),encoding='utf-8')

# Open the material view so the pixel shader is visible immediately.
bpy.context.window.scene=bpy.data.scenes['Medium']
bpy.data.texts.load(str(Path(__file__).resolve()))
bpy.data.texts.load(str(args.config.resolve()))
bpy.data.texts.load(str(HERE/'pixel_materials.py'))
for screen in bpy.data.screens:
    for ar in screen.areas:
        if ar.type=='VIEW_3D':
            ar.spaces.active.region_3d.view_perspective='CAMERA'
            ar.spaces.active.shading.type='MATERIAL'
bpy.ops.wm.save_as_mainfile(filepath=str(OUT/'reactor-prototype-v1.blend'))
print('PROTOTYPE_SAVED',OUT,flush=True)
if not args.no_render:
    selected=set(args.only.split(',')) if args.only else {s.name for s in scenes}
    for scene in scenes:
        if scene.name not in selected: continue
        scene.render.filepath=str(OUT/(scene.name.lower()+'.png'))
        print('RENDER_START',scene.name,flush=True)
        bpy.ops.render.render(write_still=True,scene=scene.name)
        print('RENDER_DONE',scene.name,flush=True)
print('COMPLETE',flush=True)
