from collections import Counter, defaultdict
from pathlib import Path
import hashlib
import json
import random
import re

p = Path(__file__).resolve().parent
subjects = [('Anatomy', 'anatomy.txt'), ('Physiology','physiology.txt'),
            ('Livestock Production Management','livestock.txt')]
sections = defaultdict(list)
questions = []
concepts = set()
m = {'Metacarpal cannon bone':['cannon bone','bovine cannon bone', 'fused third and fourth metacarpals'],
     'Vasopressin':['ADH','antidiuretic hormone'],'Adrenocorticotropic hormone':['ACTH'],
     'Thyroid-stimulating hormone':['TSH','thyrotropin'],'Follicle-stimulating hormone':['FSH'],
     'Luteinizing hormone':['LH'],'Hematocrit':['packed cell volume','PCV','haematocrit'],
     'Glenoid cavity':['glenoid fossa'],'Triacylglycerol':['triglyceride'],
     'Calcaneus':['calcaneum'],'Atlas':['C1','first cervical vertebra'],
     'Axis':['C2','second cervical vertebra'],'Dens':['odontoid process'],
     'Erythrocytes':['red blood cells','RBCs'],'Leukocytes':['white blood cells','leucocytes','WBCs'],
     'Platelets':['thrombocytes'],'Bovine':['ox','cattle'],'Rumination':['cud chewing'],
     'Immunoglobulin G':['IgG'],'Cardiac output':['CO'],'Stroke volume':['SV'],
     'Glomerular filtration rate':['GFR'],'Navel care':['umbilical care'],'Bohr effect':['the bohr effect'],
     'Cardiac output':['cardiac output','CO']}

def slug(s):
    return re.sub(r'[^a-z0-9]+', '-', s.lower()).strip('-')

def rng(key):
    return random.Random(int.from_bytes(hashlib.sha256(key.encode()).digest()[:8], 'big'))

def add(key, q, ty, prompt, answer, explanation, choices=None, rubric=None, aliases=None):
    x = dict(id=key, subject=q['subject'], topic=q['topic'], type=ty, prompt=prompt,
             answer=answer, explanation=explanation, source=q['source'], conceptId=q['conceptId'])
    if choices is not None: x['choices'] = choices
    if rubric is not None: x['rubric'] = rubric
    if aliases: x['aliases'] = aliases
    questions.append(x)

for subject, file in subjects:
    for line in (p/file).read_text().splitlines():
        if not line.strip(): continue
        if line.startswith('@'):
            topic, source = line[1:].split('|')
            continue
        term, cue, note = line.split('|')
        cid = slug(subject)+'-'+slug(term)
        assert cid not in concepts, cid
        concepts.add(cid)
        sections[(subject,topic)].append(dict(subject=subject,topic=topic,source=source,
            term=term,cue=cue,note=note,conceptId=cid))

def peers(q, group, v):
    rest = [other for other in group if other != q]
    return rng(q['conceptId']+v).sample(rest, 3)

def choices(q, group, tag, field):
    result = [q[field]] + [p[field] for p in peers(q,group,tag)]
    rng(q['conceptId']+tag+'order').shuffle(result)
    return result

def sentence(c): return c.rstrip('.')+'.'

for group in sections.values():
    for q in group:
        k, term, cue, note = q['conceptId'],q['term'],q['cue'],q['note']
        why=sentence(cue)+' '+note
        add(k+'-identify',q,'mcq','Which term matches this description? '+sentence(cue),term,why,choices(q,group,'identify','term'))
        add(k+'-recognize',q,'mcq','Which description correctly identifies '+term+'?',cue,note,choices(q,group,'recognize','cue'))
        add(k+'-recall',q,'fill',sentence(cue)+' Term: _____.',term,why,aliases=m.get(term,[]))
        add(k+'-explain',q,'short','Define “'+term+'” and give one identifying feature, function or practical relevance.',why,
            'Compare your response with these two points.',rubric=[sentence(cue),note])
        other=peers(q,group,'distinguish')[0]
        compare=[term+': '+sentence(cue),other['term']+': '+sentence(other['cue'])]
        add(k+'-distinguish',q,'short','Distinguish “'+term+'” from “'+other['term']+'” using one defining feature of each.',
            ' • '.join(compare), 'Use a specific feature for each term rather than giving a general similarity.',rubric=compare)

longs=0
for line in (p/'written.txt').read_text().splitlines():
    if not line.strip(): continue
    if line.startswith('@'):
        subject,topic,source=line[1:].split('|')
        continue
    prompt,*rubric=line.split('|')
    longs+=1
    cid=slug(subject)+'-written-'+str(longs)
    q=dict(subject=subject,topic=topic,source=source,conceptId=cid)
    add(cid,q,'long',prompt,' '.join(rubric),'Use these points as a self-marking outline, not as an exact wording requirement.',rubric=rubric)

# Quantitative exercises have independently stated parameter sets; they vary practice,
# not the number of underlying concepts taught.
for family in ('cardiac-output','hatchability'):
    for i in range(1,13):
        if family=='cardiac-output':
            hr,sv=60+4*i,40+5*i
            val=hr*sv
            q=dict(subject='Physiology',topic='Blood and cardiovascular physiology',
                   source='https://openstax.org/books/anatomy-and-physiology-2e/pages/19-4-cardiac-physiology',
                   conceptId='physiology-cardiac-output')
            add(f'calc-{family}-{i}',q,'fill',
                f'An animal has a heart rate of {hr} beats/min and a stroke volume of {sv} mL/beat. Cardiac output is _____ mL/min. Give the number only.',
                str(val),f'Cardiac output = heart rate × stroke volume = {hr} × {sv} = {val:,} mL/min.',aliases=[f'{val:,}'])
        else:
            fert,eggs=50+10*i,80+10*i
            hatched=fert-10
            val=(100*hatched/fert)
            ans=f'{val:.1f}'
            q=dict(subject='Livestock Production Management',topic='Poultry hatching and eggs',
                   source='https://extension.psu.edu/animals-and-livestock/poultry/reproduction-and-genetics',
                   conceptId='livestock-production-management-hatchability')
            add(f'calc-{family}-{i}',q,'fill',
                f'Of {eggs} eggs set, {fert} are fertile and {hatched} hatch. Hatchability per fertile egg, to one decimal place, is _____%. Give the number only.',
                ans, f'Use fertile eggs as the denominator: {hatched} ÷ {fert} × 100 = {ans}%.',
                aliases=[ans+'%']+([ans[:-2]] if ans.endswith('.0') else []))

assert len(questions)==len({x['id'] for x in questions})
assert {s for s,_ in subjects}=={x['subject'] for x in questions}
assert all(q['answer'] in q['choices'] and len(set(q['choices']))==4 for q in questions if q['type']=='mcq')
assert all(len(q['rubric'])>=2 for q in questions if q['type'] in {'short','long'})
# Split the different practice styles across the file to preserve stable variety.
rng('RAJUVAS First Professional original study edition').shuffle(questions)
info={'count':len(questions),'foundationalFacts':len(concepts),'originalEssayPrompts':longs,
      'calculationExercises':24,'byType':Counter(q['type'] for q in questions),
      'bySubject':Counter(q['subject'] for q in questions),
      'origin':'Original practice questions aligned with public RAJUVAS/VCI syllabus. Question formats repeat concepts intentionally; this is not a reproduction of past exam papers or an official answer key.',
      'syllabus':'https://rajuvas.ac.in/wp-content/uploads/2021/12/BV.Sc-AH.pdf',
      'pastExamReference':'https://elibrary.mjfveterinarycollege.org/question?page=10'}
out=('/* Generated by content/build_bank.py. Original practice questions, not official past papers. */\n'
    +'window.STUDY_BANK = '+json.dumps(questions,ensure_ascii=False,separators=(',',':'))+';\n'
    +'window.STUDY_BANK_META = '+json.dumps(info,ensure_ascii=False,separators=(',',':'))+';\n')
(p/'data.js').write_text(out)
(p.parent/'web'/'data.js').write_text(out)
print(json.dumps(info,indent=2))
