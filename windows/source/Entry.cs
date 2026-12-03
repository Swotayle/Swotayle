using System;
using System.Reflection;
using System.IO;
class Entry {
    [STAThread]static int Main(string[] args){
        AppDomain.CurrentDomain.AssemblyResolve += delegate(object sender,ResolveEventArgs e){
            var name=new AssemblyName(e.Name).Name;
            using(var input=Assembly.GetExecutingAssembly().GetManifestResourceStream(name+".dll")){
                if(input==null)return null;
                using(var copy=new MemoryStream()){input.CopyTo(copy);return Assembly.Load(copy.ToArray());}
            }
        };
        return Run(args);
    }
    [System.Runtime.CompilerServices.MethodImpl(System.Runtime.CompilerServices.MethodImplOptions.NoInlining)]
    static int Run(string[] args){return Host.Main(args);}
}
