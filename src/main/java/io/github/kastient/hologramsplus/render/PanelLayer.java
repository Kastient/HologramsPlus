package io.github.kastient.hologramsplus.render;

import java.util.*;

/** A uniform translucent area in logical font pixels, relative to the canvas centre. */
public record PanelLayer(float x,float y,int width,int height,int rgb,int opacity,boolean cut) {
    private record Run(int x,int width,int argb) {}
    private record Box(Run run,int top,int height) {}

    // Read the background before any glyphs are drawn. Remove all translucent pixels
    // from the player texture. Equal horizontal spans form one client-side rectangle.
    static List<PanelLayer> extract(byte[] image,int stride,int rows,int density) {
        int w=stride/density, h=rows/density;
        Map<Run,Integer> open=new LinkedHashMap<>();
        Set<Box> boxes=new LinkedHashSet<>();
        for(int y=0;y<=h;y++) {
            var next=new LinkedHashMap<Run,Integer>();
            for(int x=0;y<h && x<w;) {
                int offset=4*(y*density*stride+x*density);
                int alpha=image[offset+3]&255;
                if(alpha==0 || alpha==255) { x++; continue; }
                int argb=argb(image,offset);
                int start=x;
                while(x<w && argb(image,offset)==argb) {
                    x++;
                    offset+=4*density;
                }
                for(int yy=0;yy<density;yy++) {
                    int base=4*((y*density+yy)*stride+start*density);
                    Arrays.fill(image,base,base+(x-start)*density*4,(byte)0);
                }
                Run run=new Run(start,x-start,argb);
                Integer previous=open.remove(run);
                next.put(run,previous==null ? y : previous);
            }
            for(var e:open.entrySet()) boxes.add(new Box(e.getKey(),e.getValue(),y-e.getValue()));
            open=next;
        }
        if(boxes.isEmpty()) return List.of();
        var result=new ArrayList<PanelLayer>();
        // One-pixel cut corners are represented by two shorter cap rows.
        for(var b:List.copyOf(boxes)) {
            if(b.height<2 || b.run.width<3) continue;
            var cap=new Run(b.run.x+1,b.run.width-2,b.run.argb);
            var top=new Box(cap,b.top-1,1);
            var bottom=new Box(cap,b.top+b.height,1);
            if(boxes.contains(top) && boxes.contains(bottom)) {
                boxes.remove(top);
                boxes.remove(bottom);
                boxes.remove(b);
                result.add(layer(new Box(b.run,b.top-1,b.height+2),w,h,true));
            }
        }
        for(var b:boxes) result.add(layer(b,w,h,false));
        return List.copyOf(result);
    }

    private static int argb(byte[] data,int p) {
        return (data[p+3]<<24) | ((data[p]&255)<<16) | ((data[p+1]&255)<<8) | (data[p+2]&255);
    }

    private static PanelLayer layer(Box box,int w,int h,boolean cut) {
        Run r=box.run;
        return new PanelLayer(r.x+(r.width-w)*0.5f,(h-box.height)*0.5f-box.top,
                r.width,box.height,r.argb&0xffffff,Math.round((r.argb>>>24)*100f/255),cut);
    }
}
