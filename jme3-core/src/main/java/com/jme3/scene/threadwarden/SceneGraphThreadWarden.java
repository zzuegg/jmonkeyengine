package com.jme3.scene.threadwarden;

import com.jme3.parallel.ParallelExecutor;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thread warden keeps track of mutations to the scene graph and ensures that they are only done on the main thread.
 * IF the parent node is marked as being reserved for the main thread (which basically means it's connected to the
 * root node)
 * <p>
 *     Only has an effect if asserts are on
 * </p>
 */
@SuppressWarnings("SameReturnValue")
public class SceneGraphThreadWarden {

    private static final Logger logger = Logger.getLogger(SceneGraphThreadWarden.class.getName());
    
    /**
     * If THREAD_WARDEN_ENABLED is true AND asserts are on the checks are made.
     * This parameter is here to allow asserts to run without thread warden checks (by setting this parameter to false)
     */
    public static boolean THREAD_WARDEN_ENABLED = !Boolean.getBoolean("nothreadwarden");

    public static boolean ASSERTS_ENABLED = false;

    static{
        //noinspection AssertWithSideEffects
        assert ASSERTS_ENABLED = true;
    }

    private static final Object WHOLE_SCENE = new Object();
    private static final Object NOTHING = new Object();

    /**
     * The part of the scene that the current thread may modify in a parallel update.
     */
    private static final class Permit {
        /**
         * A spatial, WHOLE_SCENE or NOTHING
         */
        private final Object part;

        private Permit(Object part){
            this.part = part;
        }
    }

    public static final Map<Spatial, Thread> spatialsThatAreMainThreadReserved = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Marks the given node as being reserved for the main thread.
     * Additionally, sets the current thread as the main thread (if it hasn't already been set)
     * @param rootNode the root node of the scene graph. This is used to determine if a spatial is a child of the root node.
     *                 (Can add multiple "root" nodes, e.g. gui nodes or overlay nodes)
     */
    public static boolean setup(Node rootNode){
        if(checksDisabled()){
            return true;
        }
        Thread thisThread = Thread.currentThread();
        // The thread of an application refers to its scene, which would keep the
        // application in memory after it was stopped.
        spatialsThatAreMainThreadReserved.values().removeIf(thread -> !thread.isAlive());
        Thread existingRestriction = spatialsThatAreMainThreadReserved.get(rootNode);
        if(existingRestriction != null && existingRestriction != thisThread ){
            throw new IllegalStateException("The node is already restricted to " + existingRestriction.getName() + " but now it's being restricted to " + Thread.currentThread().getName());
        }
        setTreeRestricted(rootNode, thisThread);
        return true; // return true so can be a "side effect" of an assert
    }

    /**
     * Disables the thread warden checks (even when other asserts are on).
     * <p>
     * Alternatively can be disabled by adding the -Dnothreadwarden=true parameter
     * </p>
     */
    public static void disableChecks(){
        THREAD_WARDEN_ENABLED = false;
    }

    /**
     * Runs through the entire tree and sets the restriction state of all nodes below the given node
     * @param spatial the node (and children) to set the restriction state of
     */
    private static void setTreeRestricted(Spatial spatial, Thread threadRestriction){
        spatialsThatAreMainThreadReserved.put(spatial, threadRestriction);
        if(spatial instanceof Node){
            for(Spatial child : ((Node) spatial).getChildren()){
                setTreeRestricted(child, threadRestriction);
            }
        }
    }

    /**
     * Releases this tree from being only allowed to be mutated on the main thread
     * @param spatial the node (and children) to release the restriction state of.
     */
    private static void setTreeNotRestricted(Spatial spatial){
        spatialsThatAreMainThreadReserved.remove(spatial);
        if(spatial instanceof Node){
            for(Spatial child : ((Node) spatial).getChildren()){
                setTreeNotRestricted(child);
            }
        }
    }

    @SuppressWarnings("SameReturnValue")
    public static boolean updateRequirement(Spatial spatial, Node newParent){
        if(checksDisabled()){
            return true;
        }

        boolean shouldNowBeRestricted = newParent !=null && spatialsThatAreMainThreadReserved.containsKey(newParent);
        boolean wasPreviouslyRestricted = spatialsThatAreMainThreadReserved.containsKey(spatial);

        if(shouldNowBeRestricted || wasPreviouslyRestricted ){
            assertOnCorrectThread(spatial);
        }

        if(shouldNowBeRestricted == wasPreviouslyRestricted){
            return true;
        }
        if(shouldNowBeRestricted){
            setTreeRestricted(spatial, ParallelExecutor.getOwnerThread());
        }else{
            setTreeNotRestricted(spatial);
        }

        return true; // return true so can be a "side effect" of an assert
    }

    /**
     * This is a full reset over all options and all threads
     */
    public static boolean reset(){
        spatialsThatAreMainThreadReserved.clear();
        THREAD_WARDEN_ENABLED = !Boolean.getBoolean("nothreadwarden");
        return true; // return true so can be a "side effect" of an assert
    }

    private static boolean checksDisabled(){
       return !THREAD_WARDEN_ENABLED || !ASSERTS_ENABLED;
    }

    @SuppressWarnings("SameReturnValue")
    public static boolean assertOnCorrectThread(Spatial spatial){
        if(checksDisabled()){
            return true;
        }
        Thread restrictingThread = spatialsThatAreMainThreadReserved.get(spatial);
        if(restrictingThread!=null){
            Object permit = getPermit();
            if(permit == NOTHING){
                String message = "The spatial " + spatial + " was mutated during a parallel update of an app state that did not declare to write to the scene.";
                IllegalThreadSceneGraphMutation ex = new IllegalThreadSceneGraphMutation(message);
                logger.log(Level.WARNING, message, ex);

                throw ex;
            }
            boolean permitted = permit != null && ParallelExecutor.getOwnerThread() == restrictingThread;
            if(permitted && permit instanceof Spatial && permit != spatial && !(permit instanceof Node && spatial.hasAncestor((Node) permit))){
                String message = "The spatial " + spatial + " was mutated during a parallel update of " + permit + ". Parallel updates must only modify the updated spatial and its descendants.";
                IllegalThreadSceneGraphMutation ex = new IllegalThreadSceneGraphMutation(message);
                logger.log(Level.WARNING, message, ex);

                throw ex;
            }
            if(!permitted && Thread.currentThread() != restrictingThread){
                // log as well as throw an exception because we are running in a thread, if we are in an executor service the exception
                // might not make itself known until `get` is called on the future (and JME might crash before that happens).
                String message = "The spatial " + spatial + " was mutated on a thread other than the main thread, was mutated on " + Thread.currentThread().getName();
                IllegalThreadSceneGraphMutation ex = new IllegalThreadSceneGraphMutation(message);
                logger.log(Level.WARNING, message, ex);

                throw ex;
            }
        }
        return true; // return true so can be a "side effect" of an assert
    }

    /**
     * Declares that the current thread is going to work on a branch of the scene
     * on behalf of the thread the scene is reserved for, and will not modify
     * anything else in the scene. Only has an effect in work started by an
     * {@link ParallelExecutor}. For use by the engine.
     *
     * @param branch the topmost spatial that may be modified (not null)
     * @return the previous state, to be passed to {@link #restorePermit(java.lang.Object)}
     */
    public static Object permitBranch(Spatial branch){
        return setPermit(branch);
    }

    /**
     * Declares that the current thread is going to work on the whole scene, on
     * behalf of the thread it is reserved for and while nothing else uses the
     * scene. Only has an effect in work started by an {@link ParallelExecutor}.
     * For use by the engine.
     *
     * @return the previous state, to be passed to {@link #restorePermit(java.lang.Object)}
     */
    public static Object permitAll(){
        return setPermit(WHOLE_SCENE);
    }

    /**
     * Declares that the current thread is not going to modify any scene that is reserved for a thread. For use by the engine.
     *
     * @return the previous state, to be passed to {@link #restorePermit(java.lang.Object)}
     */
    public static Object permitNothing(){
        return setPermit(NOTHING);
    }

    /**
     * Ends the effect of {@link #permitBranch(com.jme3.scene.Spatial)} {@link #permitAll()} or {@link #permitNothing()}.
     *
     * @param previousPermit the return value of the method whose effect to end
     */
    public static void restorePermit(Object previousPermit){
        if(!checksDisabled()){
            ParallelExecutor.setContext(previousPermit);
        }
    }

    private static Object getPermit(){
        Object context = ParallelExecutor.getContext();
        return context instanceof Permit ? ((Permit) context).part : null;
    }

    private static Object setPermit(Object permit){
        if(checksDisabled()){
            return null;
        }
        // As the context, it also applies to nested parallel work.
        Object previousPermit = ParallelExecutor.getContext();
        ParallelExecutor.setContext(new Permit(permit));
        return previousPermit;
    }

    public static String getTurnOnAssertsPrompt(){
        if(ASSERTS_ENABLED){
            return "";
        } else{
            return "To get more accurate debug consider turning on asserts. This will allow JME to do additional checks which *may* find the source of the problem. To do so, add -ea to the JVM arguments.";
        }
    }

}

