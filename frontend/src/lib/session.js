import { createContext, useContext } from 'react'

export const SessionContext = createContext(null)

/** { user, settings, can(...permissions), signOut() } */
export const useSession = () => useContext(SessionContext)
