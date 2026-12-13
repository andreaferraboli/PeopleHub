import {readFile} from 'node:fs/promises'
import {initializeTestEnvironment, type RulesTestEnvironment} from '@firebase/rules-unit-testing'
import {doc, getDocFromServer, serverTimestamp, Timestamp, updateDoc, writeBatch, type Firestore} from 'firebase/firestore'
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest'
import type {Action, GameView, Phase} from '@/game/view'
import {claim, resolveGame} from './lobby'
import {Session, type Bridge} from './session'
import type {Final} from './types'

const gameId='c02dd078-6f02-4c23-bac4-01899a7c4560'
const code='AB23XY'
let env:RulesTestEnvironment
function client(uid:string, provider='anonymous') {
    // The test SDK returns the compat wrapper, accepted by the modular API.
    return env.authenticatedContext(uid,{firebase:{sign_in_provider:provider}}).firestore() as unknown as Firestore
}
async function create(owner:Firestore,game:string,roundCount:number){
    const root=doc(owner,'groupGames',gameId)
    const expireAt=Timestamp.fromMillis(Date.now()+86390000)
    await writeBatch(owner).set(root,{
        ownerUid:'andrea',controllerUid:null,code,game,roundCount,spicy:false,openJoin:true,
        createdAt:serverTimestamp(),expireAt,phase:'lobby',phaseStartedAt:serverTimestamp(),round:0,
        itemIds:[],optionCount:0,protagonistId:null,guessStartedAt:null,endRequested:false,
    }).set(doc(owner,'groupCodes',code),{gameId,expireAt}).commit()
    await writeBatch(owner).set(doc(root,'lobby/claims'),{byUid:{}})
      .set(doc(root,'players/p01'),{name:'Alex',uid:null})
      .set(doc(root,'players/p02'),{name:'Alex',uid:null})
      .set(doc(root,'players/p03'),{name:'Absent',uid:null}).commit()
    return root
}

async function phone(uid:string,bridge?:Bridge){
    const root=await resolveGame(client(uid),code)
    let view:GameView |null=null
    let failure=''
    const session=new Session({root,uid,code,bridge,lang:bridge?'it':'en',render:v=>{view=v},error:e=>{failure=e}})
    const stop=session.start()
    return {
        stop,root,view:()=>view!,send:(action:Action)=>session.send(action,view!),
        async wait(phase:Phase,index=0){
            await vi.waitFor(()=>{
                expect(failure).toBe('')
                expect([uid,view?.phase,view?.index]).toEqual([uid,phase,index])
            },{timeout:12000,interval:35})
        }
    }
}

describe.skipIf(!process.env.FIRESTORE_EMULATOR_HOST)('the actual session against Firestore rules',()=>{
    beforeAll(async()=>{
        env=await initializeTestEnvironment({projectId:'demo-peoplehub',firestore:{
            rules:await readFile(new URL('../../../firestore.rules',import.meta.url),'utf8')
        }})
    },30000)
    afterAll(async()=>env?.cleanup())
    it.each(['questo_quello','priorita'])('plays %s with host and three guests',async game=>{
        await env.clearFirestore()
        const count=game==='priorita'?2:4
        const root=await create(client('andrea','google.com'),game,count)
        const guests=await Promise.all(['a','b','c'].map(uid=>phone(uid)))
        const ended=vi.fn()
        const bridge:Bridge={
            onReady(id,uid){
                expect(id).toBe(gameId)
                void updateDoc(root,{controllerUid:uid})
            },
            onEnded:ended,close:vi.fn()
        }
        const all=[...guests]
        const wait=(phase:Phase,index=0)=>Promise.all(all.map(p=>p.wait(phase,index)))
        try {
            await wait('names')
            expect(guests[0].view().players[1].name).toContain('01')
            guests[0].send({type:'select',id:'p01'})
            guests[1].send({type:'select',id:'p02'})
            guests[2].send({type:'custom'})
            guests[2].send({type:'name',name:' Lea '})
            await wait('lobby')
            expect(await claim(guests[0].root,'a',{id:'p03'})).toBe('p01')
            expect(guests[2].view().me).toBe('p04')
            all.unshift(await phone('regia',bridge))
            const vote=(p:typeof all[number],phase:'answer'|'guess',index:number)=>{
                const codes=game==='priorita'?['0',phase==='guess' && p===all[0]?'2':'1']:['a']
                for(const code of codes)p.send({type:'vote',phase,index,code})
            }
            for(let i=0;i<count;i++){
                await wait('answer',i)
                expect(all[0].view().players).toHaveLength(4)
                for(const p of all)vote(p,'answer',i)
                await wait('guess',i)
                const star=all[i].view().me
                expect(all[1].view().round.star).toEqual(star)
                if(i===1){
                    all[0].stop()
                    all[0]=await phone('regia',bridge)
                    all[1].stop()
                    all[1]=await phone('a')
                    await wait('guess',i)
                    expect(all[1].view().round.answers.p01?.answer).toBeTruthy()
                }
                for(const p of all)if(p.view().me!==star) vote(p,'guess',i)
                await wait('reveal',i)
                expect(all[0].view().scores[star].delta).toBeGreaterThan(0)
                expect(Object.keys(all[2].view().round.answers)).toHaveLength(4)
                all[0].send({type:'next'})
                all[0].send({type:'next'})
                if(i===2){
                    await wait('ranking',i)
                    all[0].send({type:'next'})
                }
            }
            await wait('podium',count-1)
            expect(ended).toHaveBeenCalledExactlyOnceWith(gameId)
            const result=(await getDocFromServer(doc(root,'results/final'))).data() as Final
            expect(result.players.p01.answers).toHaveLength(count)
            expect(result.players.p01.answers[1].outcome).toBe(game==='priorita'?'close':'match')
            expect(result.players.host.answers.every(a=>a.guess===null)).toBe(true)
            expect(result.players.p04.name).toBe('Lea')
            expect(result.players.p03).toBeUndefined()
            expect(result.categories.reduce((n,c)=>n+c.guesses,0)).toEqual(count*3)
            for(const p of all){
                for(let i=0;i<10;i++)p.send({type:'next'})
                expect(p.view().phase).toBe('awards')
            }
        }finally{
            all.forEach(p=>p.stop())
        }
    },90000)
})
