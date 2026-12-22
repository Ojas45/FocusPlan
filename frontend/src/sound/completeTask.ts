import { plannerApi, type Task } from '../api/planner'
import { playSound } from './player'

/** Marks a task done and, once the server agrees, plays the "task done" sound. */
export async function completeTask(id: string): Promise<Task> {
  const task = await plannerApi.setStatus(id, 'complete')
  playSound('taskDone')
  return task
}
