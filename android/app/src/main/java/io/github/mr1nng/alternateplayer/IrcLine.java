package io.github.mr1nng.alternateplayer;

/** Separates IRC commands from arbitrary message content. */
final class IrcLine {
    final String prefix,command,parameters,target,message;
    private IrcLine(String p,String c,String args,String t,String m){prefix=p;command=c;parameters=args;target=t;message=m;}
    static IrcLine parse(String line){
        int pos=0;
        if(line.startsWith("@")){int end=line.indexOf(' ');if(end<0)return empty();pos=end+1;}
        if(pos<line.length()&&line.charAt(pos)==':'){int end=line.indexOf(' ',pos);if(end<0)return empty();pos=end+1;}
        String prefix=line.substring(0,pos).trim();
        int end=line.indexOf(' ',pos);if(end<0)end=line.length();
        String command=line.substring(pos,end);String params=end==line.length()?"":line.substring(end+1);
        int sep=params.indexOf(" :");
        String target=sep<0?params:params.substring(0,sep),message=sep<0?"":params.substring(sep+2);
        return new IrcLine(prefix,command,params,target,message);
    }
    private static IrcLine empty(){return new IrcLine("","","","","");}
}
