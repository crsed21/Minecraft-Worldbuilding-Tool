package dev.npcvisual.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import java.util.*;
import java.util.function.Consumer;

/** Shared canvas. Coordinates are world-space; widgets stay in GUI-space. */
public abstract class GraphScreen extends Screen {
    public static class Node {
        public final String id;
        public String title, body;
        public int color;
        public double x, y;
        public Node(String id, String title, String body, int color, double x, double y) {
            this.id=id; this.title=title; this.body=body; this.color=color; this.x=x; this.y=y;
        }
    }
    public record Edge(String from, String to, String label) {}
    protected final Screen parent;
    protected final Map<String, Node> nodes=new LinkedHashMap<>();
    protected final List<Edge> edges=new ArrayList<>();
    protected String selected, linking, status="";
    protected double panX=35, panY=65, zoom=1;
    protected int sidebar, inspectorY;
    private Node dragging;
    private boolean panning;
    protected GraphScreen(String title, Screen parent) { super(Text.literal(title)); this.parent=parent; }
    protected abstract void toolbar();
    protected abstract void inspector();
    protected abstract void connect(String source, String target);
    protected boolean editable() { return true; }
    @Override protected void init() {
        sidebar=Math.max(130,width-Math.min(220,width/2));
        clearChildren(); toolbar(); inspectorY=58; inspector();
    }
    protected void refresh() { init(); }
    protected void top(String label, int x, int w, Runnable click) {
        double scale=Math.min(1.0,width/382.0);
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b->click.run()).dimensions((int)(x*scale),8,(int)(w*scale),20).build());
    }
    protected void action(String label, Runnable click) {
        int h=height<250?16:20, step=height<250?18:24;
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b->click.run()).dimensions(sidebar+8,inspectorY,width-sidebar-16,h).build()); inspectorY+=step;
    }
    protected void field(String value, Consumer<String> update) {
        TextFieldWidget f=new TextFieldWidget(textRenderer,sidebar+10,inspectorY,width-sidebar-20,20,Text.literal("Значение"));
        f.setMaxLength(32767); f.setText(value); f.setChangedListener(update); addDrawableChild(f); inspectorY+=24;
    }
    protected void editText(String value, Consumer<String> update) {
        client.setScreen(new noppes.npcs.shared.client.gui.GuiTextAreaScreen(value) {
            @Override public void close() { update.accept(text); client.setScreen(GraphScreen.this); }
        });
    }
    protected void textLabel(String label) { status=label; }
    protected void startLink() { if(selected!=null) { linking=selected; status="Выберите узел назначения. Esc — отменить связь."; } }
    protected void resetView() { panX=35; panY=65; zoom=0.8; }
    @Override public boolean shouldPause() { return false; }
    @Override public void onClose() { client.setScreen(parent); }
    private double wx(double x) { return (x-panX)/zoom; }
    private double wy(double y) { return (y-panY)/zoom; }
    protected boolean onCanvas(double x,double y) { return x<sidebar && y>=36 && y<height-24; }
    private Node hit(double x,double y) {
        var list=new ArrayList<>(nodes.values()); Collections.reverse(list);
        for(Node n:list) if(wx(x)>=n.x && wx(x)<=n.x+170 && wy(y)>=n.y && wy(y)<=n.y+94) return n;
        return null;
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(!onCanvas(x,y)) return super.mouseClicked(x,y,button);
        setFocused(null);
        if(button==1 || button==2) { panning=true; return true; }
        Node n=hit(x,y);
        if(button==0 && n!=null) {
            if(linking!=null && editable()) { connect(linking,n.id); linking=null; refresh(); return true; }
            selected=n.id;
            if(wx(x)>n.x+157 && editable()) startLink(); else dragging=n;
            refresh(); return true;
        }
        if(button==0) { panning=true; selected=null; refresh(); return true; }
        return false;
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy) {
        if(dragging!=null) { dragging.x+=dx/zoom; dragging.y+=dy/zoom; return true; }
        if(panning) { panX+=dx; panY+=dy; return true; }
        return super.mouseDragged(x,y,b,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int b) { dragging=null; panning=false; return super.mouseReleased(x,y,b); }
    @Override public boolean mouseScrolled(double x,double y,double amount) {
        if(!onCanvas(x,y)) return super.mouseScrolled(x,y,amount);
        double oldX=wx(x),oldY=wy(y); zoom=MathHelper.clamp(zoom*Math.pow(1.12,amount),0.3,1.7);
        panX=x-oldX*zoom; panY=y-oldY*zoom; return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(key==256 && linking!=null) { linking=null; status="Связь отменена"; return true; }
        return super.keyPressed(key,scan,mods);
    }
    private void line(DrawContext c,double x1,double y1,double x2,double y2,int color) {
        int steps=Math.max(1,(int)(Math.max(Math.abs(x2-x1),Math.abs(y2-y1))));
        for(int i=0;i<=steps;i++) { double t=(double)i/steps; int x=(int)(x1+(x2-x1)*t), y=(int)(y1+(y2-y1)*t); c.fill(x,y,x+2,y+2,color); }
    }
    @Override public void render(DrawContext c,int mx,int my,float delta) {
        c.fill(0,0,width,height,0xff141a21);
        c.enableScissor(0,36,sidebar,height-24);
        double step=24*zoom;
        for(double x=panX%step;x<sidebar;x+=step)c.fill((int)x,36,(int)x+1,height-24,0xff202a34);
        for(double y=36+(panY-36)%step;y<height-24;y+=step)c.fill(0,(int)y,sidebar,(int)y+1,0xff202a34);
        c.getMatrices().push(); c.getMatrices().translate(panX,panY,0); c.getMatrices().scale((float)zoom,(float)zoom,1);
        for(Edge edge:edges) {
            Node a=nodes.get(edge.from),b=nodes.get(edge.to); if(a==null||b==null)continue;
            line(c,a.x+170,a.y+47,b.x,b.y+47,0xff69aee5);
            if(!edge.label.isBlank())c.drawText(textRenderer,edge.label,(int)((a.x+170+b.x)/2),(int)((a.y+b.y)/2)+35,0xffb3cbe0,false);
        }
        for(Node n:nodes.values()) {
            int x=(int)n.x,y=(int)n.y;
            c.fill(x,y,x+170,y+94,0xff24313e); c.fill(x,y,x+170,y+19,n.color);
            if(n.id.equals(selected))c.drawBorder(x-1,y-1,172,96,0xffffce69);
            c.drawText(textRenderer,textRenderer.trimToWidth(n.title,153),x+6,y+5,0xffffffff,false);
            var rows=textRenderer.wrapLines(Text.literal(n.body),156);
            for(int i=0;i<Math.min(6,rows.size());i++)c.drawText(textRenderer,rows.get(i),x+6,y+25+i*10,0xffd9e3ec,false);
            c.fill(x+163,y+42,x+173,y+52,0xff9cc7e8);
        }
        c.getMatrices().pop();
        if(linking!=null && nodes.containsKey(linking)) { Node a=nodes.get(linking); line(c,panX+(a.x+170)*zoom,panY+(a.y+47)*zoom,mx,my,0xffffce69); }
        c.disableScissor(); c.fill(sidebar,36,width,height-24,0xff1e2732);
        c.drawText(textRenderer,"СВОЙСТВА",sidebar+10,43,0xff9eacbc,false);
        c.fill(0,height-24,width,height,0xff10161c);
        c.drawText(textRenderer,textRenderer.trimToWidth(status.isBlank()?"Колесо: масштаб • ПКМ: сдвиг • порт справа: связь":status,width-12),6,height-16,0xffaebfd0,false);
        super.render(c,mx,my,delta);
    }
}
