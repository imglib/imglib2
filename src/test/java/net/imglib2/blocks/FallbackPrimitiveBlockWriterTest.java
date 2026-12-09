/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import static net.imglib2.blocks.PrimitiveBlockWriterTest.DIMS;
import static net.imglib2.blocks.PrimitiveBlockWriterTest.blockSize;
import static net.imglib2.blocks.PrimitiveBlockWriterTest.blocks;
import static net.imglib2.blocks.PrimitiveBlockWriterTest.createImg;
import static net.imglib2.blocks.PrimitiveBlockWriterTest.values;
import static net.imglib2.blocks.PrimitiveBlockWriterTest.writeReference;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

import java.util.Random;

import net.imglib2.Interval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.array.IntArray;
import net.imglib2.img.list.ListImg;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.integer.IntType;
import net.imglib2.util.Intervals;
import net.imglib2.view.Views;
import org.junit.Test;

/**
 * Runs all of {@link PrimitiveBlockWriterTest} against {@link
 * FallbackPrimitiveBlockWriter}, and adds tests for routing to the fall-back
 * (subsample view, non-native {@code ListImg} root).
 */
public class FallbackPrimitiveBlockWriterTest extends PrimitiveBlockWriterTest
{
	@Override
	protected < T extends NativeType< T > > PrimitiveBlockWriter< T > createWriter( final RandomAccessibleInterval< T > view )
	{
		return new FallbackPrimitiveBlockWriter<>( view, view.getType() );
	}

	@Test
	public void testRoutingSubsample()
	{
		final ArrayImg< IntType, IntArray > img = createImg();
		final ArrayImg< IntType, IntArray > ref = createImg();
		final RandomAccessibleInterval< IntType > view = Views.subsample( img, 2, 1, 3 );
		final RandomAccessibleInterval< IntType > refView = Views.subsample( ref, 2, 1, 3 );
		final PrimitiveBlockWriter< IntType > writer = PrimitiveBlockWriter.of( view, PrimitiveBlocks.OnFallback.ACCEPT );
		assertTrue( writer instanceof FallbackPrimitiveBlockWriter );

		final Random random = new Random( 1 );
		for ( final Interval block : blocks( view, random ) )
		{
			final long[] pos = block.minAsLongArray();
			final int[] size = blockSize( block );
			final int[] data = new int[ ( int ) Intervals.numElements( block ) ];
			for ( int i = 0; i < data.length; ++i )
				data[ i ] = random.nextInt( 1000 );
			writer.write( pos, data, size );
			writeReference( refView, pos, size, data );
			assertArrayEquals( Intervals.toString( block ),
					ref.update( null ).getCurrentStorageArray(),
					img.update( null ).getCurrentStorageArray() );
		}
	}

	@Test
	public void testRoutingListImg()
	{
		final ListImg< IntType > img = new ListImg<>( DIMS, new IntType() );
		final ArrayImg< IntType, IntArray > ref = createImg();
		Views.flatIterable( img ).forEach( t -> t.set( -1 ) );
		final RandomAccessibleInterval< IntType > view = Views.rotate( img, 0, 2 );
		final RandomAccessibleInterval< IntType > refView = Views.rotate( ref, 0, 2 );
		final PrimitiveBlockWriter< IntType > writer = PrimitiveBlockWriter.of( view, PrimitiveBlocks.OnFallback.ACCEPT );
		assertTrue( writer instanceof FallbackPrimitiveBlockWriter );

		final Random random = new Random( 1 );
		for ( final Interval block : blocks( view, random ) )
		{
			final long[] pos = block.minAsLongArray();
			final int[] size = blockSize( block );
			final int[] data = new int[ ( int ) Intervals.numElements( block ) ];
			for ( int i = 0; i < data.length; ++i )
				data[ i ] = random.nextInt( 1000 );
			writer.write( pos, data, size );
			writeReference( refView, pos, size, data );
			assertArrayEquals( Intervals.toString( block ), ref.update( null ).getCurrentStorageArray(), values( img ) );
		}
	}
}
