from pathlib import Path
from urllib.request import urlretrieve
from shutil import copyfile
from fontTools.ttLib import TTFont
from fontTools import subset
from fontTools.varLib.instancer import instantiateVariableFont

tools=Path(__file__).resolve().parent
cache=tools/'output'
app=tools.parent/'android'
dest=app/'core-designsystem/src/main/res/font'
licenses=app/'core-designsystem/src/main/assets/licenses'
for d in [cache,dest,licenses]: d.mkdir(parents=True,exist_ok=True)
text=''.join(p.read_text(encoding='utf8') for p in [*app.glob('*/src/main/**/*.kt'),*cache.glob('*.json')])
text+='动作解剖库训练手稿搜索肌群关节方向参与肌肉常见错误动作要点目标代偿肌主动协同稳定浅层剥离还原全身男女性别返回播放暂停倍速向心顶峰离心关节参考静态图版起点止点功能换侧放大旋转轻触查看全部部位肩胸背手臂核心臀腿未找到匹配结果清空个动作加载中模型重试重置关闭双指缩放拖动选择点按聚焦解剖图谱索引切换观察细节基本解剖位置页第册来源第参考范围示意图示轨迹单关节范围非训练建议无相关动作检索图谱滑动筛选离线阅读已收录图鉴向下展开折叠复位说明参考角度图解教材缩小屈伸展收内外侧前后上下降横向拉伸弯曲运动轨迹常见偏差要领分级高亮本地资源不可用调节视角练习对照 · × — → ← ‹ › ° × – ，。／、：♂♀✓★☆⋯−＋•ⓘ奶油羊皮纸暗夜粘贴显示隐藏休息组间全层删末组误触重选标记完成下一项纠偏外观主题本地备份导出导入数据趋势日历记录统计概览频率均次累计本组总容量专注恢复'
specs=[
    ('cormorantgaramond','CormorantGaramond-Italic',[(None,500)]),
    ('jetbrainsmono','JetBrainsMono',[(None,400),('semibold',600)]),
    ('notosanssc','NotoSansSC',[(None,400),('semibold',600),('bold',700)]),
    ('notoserifsc','NotoSerifSC',[(None,500),('bold',700)]),
]
for name,file,weights in specs:
    url='https://raw.githubusercontent.com/google/fonts/main/ofl/'+name+'/'
    for ext,path in [('ttf',file+'%5Bwght%5D.ttf'),('txt','OFL.txt')]:
        local=cache/(name+'.'+ext)
        if not local.exists(): urlretrieve(url+path,local)
    copyfile(cache/(name+'.txt'),licenses/(name+'.txt'))
    for suffix,weight in weights:
        font=TTFont(cache/(name+'.ttf'))
        if name.startswith('noto'):
            sub=subset.Subsetter()
            sub.populate(text=text,unicodes=range(32,127))
            sub.subset(font)
        instantiateVariableFont(font,{'wght':weight},inplace=True)
        out_name=f'{name}_{suffix}.ttf' if suffix else f'{name}.ttf'
        font.save(dest/out_name)
        print(out_name,len(font.getBestCmap()))
