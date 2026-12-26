"""Trusted test command copied into a separately built worker test image."""
import pathlib, subprocess, sys, tempfile, os, json
root=pathlib.Path('/workspace')
py_tests=['integration_test','cloud_capability_test','convenience_test','nexus_test','workspace_test','automatic_workspace_test','development_worker_test','accuracy_test','charter_test','personal_storage_test','backup_test','free_independence_test','english_intelligence_test','cognitive900_test','identity110_test']
for name in py_tests:
    print('Running',name,flush=True)
    subprocess.run([sys.executable,str(root/'host-tests'/(name+'.py'))],cwd=root,check=True,timeout=100)
java=root/'app/src/main/java/org/genesis/preview' 
with tempfile.TemporaryDirectory() as d:
    sources=['NativeChat','GenerationPolicy','MediaFiles','StoragePolicy','ReleasePolicy','ChatLayoutPolicy','AutomaticUpdatePolicy','Lang','UiGerman']
    tests=['GenerationPolicyTest','MediaFilesTest','StoragePolicyTest','ReleasePolicyTest','NeuralVoicePolicyTest','ChatLayoutPolicyTest','AutomaticUpdatePolicyTest']
    subprocess.run(['javac','-d',d,*[str(java/(x+'.java')) for x in sources],*[str(root/'host-tests'/(x+'.java')) for x in tests]],check=True,timeout=60)
    for t in tests:subprocess.run(['java','-cp',d,'org.genesis.preview.'+t],check=True,timeout=60)
if (root/'host-tests'/'.genesis-generated-checks.json').exists():
    print('Running generated_candidate_checks',flush=True)
    subprocess.run([sys.executable,'-I','-c',"import pathlib,sys,json,importlib\nroot=pathlib.Path('/workspace')\nprobe=root/'host-tests'/'.genesis-generated-checks.json'\nif probe.is_symlink() or probe.stat().st_size>24576:raise ValueError('Invalid generated checks')\nchecks=json.loads(probe.read_text(encoding='utf-8'))\nallowed={\n  'native_intents':{'key','self_intent','is_follow','is_source_follow','research_intent','memory_intent'},\n  'native_workspace':{'mode','route'},'native_research':{'clean'},\n  'native_lab':{'year','crossref_year','validate_text','document','csv_report','json_report'},\n  'native_evolution':{'prime_factor','prime_reply','math_claim_problem','response_problem','local_plan','topic_command'}}\nif not isinstance(checks,list) or not 1<=len(checks)<=15:raise ValueError('Invalid generated check count')\nsys.path.insert(0,str(root/'app/src/main/python'))\nimport importlib\nfor entry in checks:\n    if not isinstance(entry,dict) or set(entry)!={'module','function','args','expected'} or entry['function'] not in allowed.get(entry['module'],set()) or not isinstance(entry['args'],list) or len(entry['args'])>5:raise ValueError('Non-approved check')\n    value=getattr(importlib.import_module(entry['module']),entry['function'])(*entry['args'])\n    # JSON normalization permits tuple results without accepting arbitrary assertion code.\n    if json.dumps(value,sort_keys=True,ensure_ascii=True)!=json.dumps(entry['expected'],sort_keys=True,ensure_ascii=True):raise AssertionError('Generated data check did not match expected value')\nprint('Generated data checks completed:',len(checks),flush=True)\n"],cwd=root,check=True,timeout=60)
print('Configured host checks completed. Android APK/device tests are not included.',flush=True)
