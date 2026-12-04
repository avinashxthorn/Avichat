/* A small offline WebGL viewer. Runtime uses no third-party code or network. */
(() => {
  const data = globalThis.SPOT_MESHES;
  const vertex = `
    attribute vec3 aPos; attribute vec3 aNormal;
    uniform mat3 uRot; uniform vec2 uScale;
    varying vec3 normal;
    void main() {
      vec3 p = uRot * aPos;
      normal = uRot * aNormal;
      gl_Position = vec4(p.xy * uScale, -.65 * p.z, 1.0);
    }`;
  const fragment = `
    precision mediump float; varying vec3 normal;
    void main() {
      vec3 n = normalize(normal);
      vec3 lamp = normalize(vec3(-.45,.60,.70));
      float diffuse = max(dot(n, lamp), 0.);
      float rim = pow(1. - abs(n.z), 2.);
      vec3 c = vec3(.76,.68,.55) * (.44 + .61 * diffuse + .1 * rim) + vec3(.10,.09,.08);
      gl_FragColor = vec4(c, 1.);
    }`;
  function unpack(value, Type) {
    const s = atob(value), out = new Uint8Array(s.length);
    for(let i=0;i<s.length;i++) out[i] = s.charCodeAt(i);
    return new Type(out.buffer);
  }
  const clamp = (x,lo,hi) => Math.min(hi,Math.max(lo,x));
  globalThis.mountSpotModel = function (canvas, id) {
    const shape = data[id];
    if (!shape || !canvas) return () => {};
    const still = globalThis.SPOT_BANK?.find(s=>s.id===id)?.image;
    const label = 'Interactive bovine bone scan. Drag or use arrow keys to rotate. Pinch or press + and - to zoom. Press Home to reset.';
    canvas.tabIndex=0;
    canvas.setAttribute('aria-label', label);
    canvas.title=label;
    canvas.style.touchAction='none';
    canvas.style.cursor='grab';
    canvas.style.backgroundRepeat='no-repeat';
    canvas.style.backgroundPosition='center';
    canvas.style.backgroundSize='contain';
    if (still) canvas.style.backgroundImage='url("'+still+'")';
    const gl = canvas.getContext('webgl', {alpha:true,antialias:true,premultipliedAlpha:false, preserveDrawingBuffer:true});
    if (!gl) {
      canvas.setAttribute('aria-label','Still render of bovine bone scan. Interactive 3D is unsupported on this device.');
      return () => {};
    }
    const program = gl.createProgram();
    const compile = (src,type) => {
      const shader = gl.createShader(type);
      gl.shaderSource(shader,src); gl.compileShader(shader);
      if(!gl.getShaderParameter(shader,gl.COMPILE_STATUS)) {
        const error = gl.getShaderInfoLog(shader);
        gl.deleteShader(shader);
        throw Error(error);
      }
      gl.attachShader(program,shader);
      gl.deleteShader(shader);
    };
    try {
      compile(vertex,gl.VERTEX_SHADER);compile(fragment,gl.FRAGMENT_SHADER);
      gl.linkProgram(program);
      if(!gl.getProgramParameter(program,gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(program));
    } catch(error) {
      console.warn("Specimen 3D unavailable:", error.message);
      gl.deleteProgram(program);
      return () => {};
    }
    gl.useProgram(program);
    const buffers = [];
    function upload(type, array) {
      const b=gl.createBuffer();
      buffers.push(b);
      gl.bindBuffer(type,b); gl.bufferData(type,array,gl.STATIC_DRAW);
    }
    function attr(name, array, type) {
      upload(gl.ARRAY_BUFFER,array);
      const n=gl.getAttribLocation(program,name);
      gl.enableVertexAttribArray(n);
      gl.vertexAttribPointer(n,3,type,true,0,0);
    }
    attr('aPos',unpack(shape.p,Int16Array),gl.SHORT);
    attr('aNormal',unpack(shape.n,Int8Array),gl.BYTE);
    const indices=unpack(shape.i,Uint16Array);
    upload(gl.ELEMENT_ARRAY_BUFFER,indices);
    const uRot=gl.getUniformLocation(program,'uRot'), uScale=gl.getUniformLocation(program,'uScale');
    gl.enable(gl.DEPTH_TEST);
    gl.clearColor(0,0,0,0);
    let yaw=shape.yaw,pitch=shape.pitch,zoom=1,disposed=false;
    let frame=0;
    canvas.style.backgroundImage='none';
    function draw(){
      frame=0;
      if(disposed || gl.isContextLost()) return;
      const dpr=Math.min(devicePixelRatio||1,2);
      const w=Math.max(1,Math.round(canvas.clientWidth*dpr)),h=Math.max(1,Math.round(canvas.clientHeight*dpr));
      if(canvas.width!==w)canvas.width=w;
      if(canvas.height!==h)canvas.height=h;
      gl.viewport(0,0,w,h);
      gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);
      const a=Math.cos(yaw),b=Math.sin(yaw),c=Math.cos(pitch),d=Math.sin(pitch);
      gl.uniformMatrix3fv(uRot,false,[a,d*b,-c*b, 0,c,d, b,-d*a,c*a]);
      const fit=.88*zoom*Math.min(w,h);
      gl.uniform2f(uScale,fit/w,fit/h);
      gl.drawElements(gl.TRIANGLES,indices.length,gl.UNSIGNED_SHORT,0);
    }
    function redraw(){if(!frame)frame=requestAnimationFrame(draw);}
    const active=new Map();
    const separation=()=>{
      if(active.size!==2) return null;
      const [a,b]=active.values();
      return Math.max(8,Math.hypot(a.x-b.x,a.y-b.y));
    };
    function down(e){
      if((e.pointerType==='mouse'&&e.button!==0)||active.size>=2)return;
      active.set(e.pointerId,{x:e.clientX,y:e.clientY});
      try{canvas.setPointerCapture(e.pointerId);}catch(_){}
      canvas.style.cursor='grabbing';
    }
    function move(e){
      const prev=active.get(e.pointerId);
      if(!prev)return;
      const before=separation();
      active.set(e.pointerId,{x:e.clientX,y:e.clientY});
      if(before) zoom=clamp(zoom*separation()/before,.6,3.);
      else {
        yaw+=(e.clientX-prev.x)*.011;
        pitch=clamp(pitch+(e.clientY-prev.y)*.011,-Math.PI*.49,Math.PI*.49);
      }
      redraw();
    }
    function release(e){
      active.delete(e.pointerId);
      if(!active.size)canvas.style.cursor='grab';
    }
    function reset(){yaw=shape.yaw; pitch=shape.pitch; zoom=1; redraw();}
    function wheel(e){
      if(document.activeElement!==canvas)return;
      e.preventDefault(); zoom=clamp(zoom*Math.exp(-e.deltaY*.001),.6,3.); redraw();
    }
    function key(e){
      if(e.key==='ArrowLeft')yaw-=.15;
      else if(e.key==='ArrowRight')yaw+=.15;
      else if(e.key==='ArrowUp')pitch=clamp(pitch-.15,-1.54,1.54);
      else if(e.key==='ArrowDown')pitch=clamp(pitch+.15,-1.54,1.54);
      else if(e.key==='+'||e.key==='=')zoom=Math.min(3,zoom*1.12);
      else if(e.key==='-')zoom=Math.max(.6,zoom/1.12);
      else if(e.key==='Home')reset();
      else return;
      e.preventDefault(); redraw();
    }
    const events = {pointerdown:down,pointermove:move,pointerup:release,pointercancel:release,lostpointercapture:release,dblclick:reset,wheel,keydown:key};
    Object.entries(events).forEach(([type,handler])=>canvas.addEventListener(type,handler,type==='wheel'?{passive:false}:false));
    const resize = typeof ResizeObserver === 'function' ? new ResizeObserver(redraw) : null;
    resize?.observe(canvas);
    if(!resize) addEventListener('resize',redraw);
    draw();
    return () => {
      disposed=true; if(frame)cancelAnimationFrame(frame); resize?.disconnect();
      if(!resize)removeEventListener('resize',redraw);
      Object.entries(events).forEach(([type,handler])=>canvas.removeEventListener(type,handler));
      buffers.forEach(b=>gl.deleteBuffer(b));gl.deleteProgram(program);
    };
  };
})();
