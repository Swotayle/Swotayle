using System.Collections.Generic;
using System.Drawing;
using System.Windows.Forms;
using WindowsInput;
using WindowsInput.Native;
internal static class Input {
    static readonly InputSimulator sim=new InputSimulator();
    static int buttons;
    static readonly HashSet<VirtualKeyCode> held=new HashSet<VirtualKeyCode>();
    internal static void Pointer(int x,int y,int mask){
        var area=Screen.PrimaryScreen.Bounds;
        if(!new Rectangle(0,0,area.Width,area.Height).Contains(x,y))return;
        Cursor.Position=new Point(x+area.X,y+area.Y);
        if(((mask^buttons)&1)!=0){if((mask&1)!=0)sim.Mouse.LeftButtonDown();else sim.Mouse.LeftButtonUp();}
        if(((mask^buttons)&4)!=0){if((mask&4)!=0)sim.Mouse.RightButtonDown();else sim.Mouse.RightButtonUp();}
        if((mask&~buttons&8)!=0)sim.Mouse.VerticalScroll(1);
        if((mask&~buttons&16)!=0)sim.Mouse.VerticalScroll(-1);
        if((mask&~buttons&32)!=0)sim.Mouse.HorizontalScroll(-1);
        if((mask&~buttons&64)!=0)sim.Mouse.HorizontalScroll(1);
        buttons=mask;
    }
    internal static void Key(int sym,bool down){
        var codes=new Dictionary<int,int>{{0xff08,8},{0xff09,9},{0xff0d,13},{0xff1b,27},{0xffff,46},{0xff51,37},{0xff52,38},{0xff53,39},{0xff54,40},{0xffe1,160},{0xffe2,161},{0xffe3,162},{0xffe4,163},{0xffe9,164},{0xffea,165},{0xffeb,91},{0xffec,92}};
        int vk;if(codes.TryGetValue(sym,out vk)){var k=(VirtualKeyCode)vk;if(down){sim.Keyboard.KeyDown(k);held.Add(k);}else{sim.Keyboard.KeyUp(k);held.Remove(k);}return;}
        int cp=sym>=0x1000000?sym-0x1000000:sym;
        if(cp>=97 && cp<=122)cp-=32;
        if(cp>=65 && cp<=90){
            var key=(VirtualKeyCode)cp;
            if(!down && held.Remove(key)){sim.Keyboard.KeyUp(key);return;}
            if(down && (held.Contains((VirtualKeyCode)162)||held.Contains((VirtualKeyCode)163)||held.Contains((VirtualKeyCode)164)||held.Contains((VirtualKeyCode)165)||held.Contains((VirtualKeyCode)91)||held.Contains((VirtualKeyCode)92))){
                held.Add(key);sim.Keyboard.KeyDown(key);return;
            }
        }
        cp=sym>=0x1000000?sym-0x1000000:sym;
        if(down && (sym<=255 || sym>=0x1000000) && cp>=32 && cp<=0x10ffff && !(cp>=0xd800 && cp<=0xdfff))sim.Keyboard.TextEntry(char.ConvertFromUtf32(cp));
    }
    internal static void Release(){if((buttons&1)!=0)sim.Mouse.LeftButtonUp();if((buttons&4)!=0)sim.Mouse.RightButtonUp();buttons=0;foreach(var k in held)sim.Keyboard.KeyUp(k);held.Clear();}
}


