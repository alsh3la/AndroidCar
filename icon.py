from PIL import Image, ImageDraw
S=768
im=Image.new("RGBA",(S,S),(0,0,0,0)); d=ImageDraw.Draw(im)
d.rounded_rectangle((24,24,S-24,S-24),150,fill=(14,18,23,255))
c=(124,196,255,255); w=54; cx=S//2-20
d.line([(cx-130,254),(cx+130,514),(cx,634),(cx,134),(cx+130,254),(cx-130,514)],fill=c,width=w,joint="curve")
for p in [(cx-130,254),(cx-130,514)]: d.ellipse((p[0]-w/2,p[1]-w/2,p[0]+w/2,p[1]+w/2),fill=c)
px,py=S-190,220
d.rounded_rectangle((px-62,py-17,px+62,py+17),17,fill=(241,244,247,255)); d.rounded_rectangle((px-17,py-62,px+17,py+62),17,fill=(241,244,247,255))
im.resize((192,192),Image.LANCZOS).save("res/drawable-xhdpi/icon.png")
